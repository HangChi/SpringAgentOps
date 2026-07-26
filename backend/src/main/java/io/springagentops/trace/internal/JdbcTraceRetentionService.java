package io.springagentops.trace.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import io.springagentops.trace.ContentStore;
import io.springagentops.trace.TraceRetention;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Bounded retention executor with durable per-object retry state. */
public final class JdbcTraceRetentionService implements TraceRetention {

    private static final int MAX_BATCH = 1_000;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ContentStore contentStore;
    private final Clock clock;

    public JdbcTraceRetentionService(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ContentStore contentStore,
            Clock clock) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.contentStore = contentStore;
        this.clock = clock;
    }

    @Override
    public BatchResult deleteExpiredTraces(String projectId, Instant cutoff, int batchSize) {
        validate(projectId, batchSize);
        List<ContentRow> content = transactions.execute(status -> {
            List<byte[]> traceIds = jdbc.query("SELECT external_trace_id FROM trace_record "
                            + "WHERE project_id = ? AND COALESCE(ended_at, started_at) < ? "
                            + "ORDER BY COALESCE(ended_at, started_at), external_trace_id "
                            + "LIMIT ? FOR UPDATE SKIP LOCKED",
                    (result, row) -> result.getBytes(1),
                    projectId, local(cutoff), batchSize);
            List<ContentRow> selected = new ArrayList<>();
            for (byte[] traceId : traceIds) {
                selected.addAll(jdbc.query("SELECT opaque_reference, staging_token, delete_attempts "
                                + "FROM content_reference WHERE project_id = ? AND external_trace_id = ? "
                                + "AND status <> 'DELETED'",
                        (result, row) -> new ContentRow(
                                result.getString("opaque_reference"),
                                result.getString("staging_token"),
                                result.getInt("delete_attempts")),
                        projectId, traceId));
                jdbc.update("UPDATE content_reference SET status = 'DELETE_PENDING', next_attempt_at = ? "
                                + "WHERE project_id = ? AND external_trace_id = ? AND status <> 'DELETED'",
                        now(), projectId, traceId);
                jdbc.update("DELETE FROM trace_record WHERE project_id = ? AND external_trace_id = ?",
                        projectId, traceId);
            }
            return selected;
        });
        return deleteObjects(content == null ? List.of() : content);
    }

    @Override
    public BatchResult deleteExpiredContent(String projectId, Instant cutoff, int batchSize) {
        validate(projectId, batchSize);
        List<ContentRow> content = transactions.execute(status -> {
            List<ContentRow> selected = jdbc.query("SELECT opaque_reference, staging_token, delete_attempts "
                            + "FROM content_reference WHERE project_id = ? AND staged_at < ? "
                            + "AND status IN ('AVAILABLE', 'DELETE_PENDING') "
                            + "AND (next_attempt_at IS NULL OR next_attempt_at <= ?) "
                            + "ORDER BY staged_at, internal_id LIMIT ? FOR UPDATE SKIP LOCKED",
                    (result, row) -> new ContentRow(
                            result.getString("opaque_reference"),
                            result.getString("staging_token"),
                            result.getInt("delete_attempts")),
                    projectId, local(cutoff), now(), batchSize);
            for (ContentRow row : selected) {
                jdbc.update("UPDATE content_reference SET status = 'DELETE_PENDING', next_attempt_at = ? "
                                + "WHERE project_id = ? AND opaque_reference = ?",
                        now(), projectId, row.reference());
            }
            return selected;
        });
        return deleteObjects(content == null ? List.of() : content);
    }

    public int deleteExpiredIdempotency(Instant cutoff, int batchSize) {
        validateBatch(batchSize);
        Integer deleted = transactions.execute(status -> {
            List<byte[]> ids = jdbc.query("SELECT internal_id FROM request_idempotency "
                            + "WHERE expires_at < ? ORDER BY expires_at, internal_id "
                            + "LIMIT ? FOR UPDATE SKIP LOCKED",
                    (result, row) -> result.getBytes(1), local(cutoff), batchSize);
            int count = 0;
            for (byte[] id : ids) {
                count += jdbc.update("DELETE FROM request_idempotency WHERE internal_id = ?", id);
            }
            return count;
        });
        return deleted == null ? 0 : deleted;
    }

    private BatchResult deleteObjects(List<ContentRow> selected) {
        int deleted = 0;
        int retries = 0;
        for (ContentRow row : selected) {
            try {
                ContentStore.ContentReference reference = new ContentStore.ContentReference(row.reference());
                contentStore.discard(new ContentStore.StagedContent(reference, row.stagingToken()));
                contentStore.delete(reference);
                jdbc.update("UPDATE content_reference SET status = 'DELETED', next_attempt_at = NULL, "
                                + "last_error_code = NULL WHERE opaque_reference = ?",
                        row.reference());
                deleted++;
            }
            catch (RuntimeException failure) {
                int attempt = row.attempts() + 1;
                Duration delay = Duration.ofSeconds(Math.min(3_600L, 30L << Math.min(attempt - 1, 6)));
                jdbc.update("UPDATE content_reference SET status = 'DELETE_PENDING', "
                                + "delete_attempts = ?, next_attempt_at = ?, "
                                + "last_error_code = 'CONTENT_DELETE_FAILED' WHERE opaque_reference = ?",
                        attempt, local(clock.instant().plus(delay)), row.reference());
                retries++;
            }
        }
        return new BatchResult(selected.size(), deleted, retries);
    }

    private LocalDateTime now() {
        return local(clock.instant());
    }

    private static LocalDateTime local(Instant value) {
        return LocalDateTime.ofInstant(value, ZoneOffset.UTC);
    }

    private static void validate(String projectId, int batchSize) {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("projectId is required");
        }
        validateBatch(batchSize);
    }

    private static void validateBatch(int batchSize) {
        if (batchSize < 1 || batchSize > MAX_BATCH) {
            throw new IllegalArgumentException("batchSize must be between 1 and 1000");
        }
    }

    public record BatchResult(int selected, int deleted, int retryScheduled)
            implements TraceRetention.Result {
    }

    private record ContentRow(String reference, String stagingToken, int attempts) {
    }
}
