package io.springagentops.trace.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import io.springagentops.trace.ContentStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Claims and retries post-commit content finalization without unbounded scans. */
public final class JdbcContentOutboxWorker {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ContentStore contentStore;
    private final Clock clock;
    private final int maxAttempts;

    public JdbcContentOutboxWorker(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ContentStore contentStore,
            Clock clock,
            int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be positive");
        }
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.contentStore = contentStore;
        this.clock = clock;
        this.maxAttempts = maxAttempts;
    }

    public int runBatch(int batchSize, Duration lease) {
        if (batchSize < 1 || batchSize > 1_000 || lease == null
                || lease.isZero() || lease.isNegative()) {
            throw new IllegalArgumentException("bounded batchSize and positive lease are required");
        }
        List<OutboxRow> rows = transactions.execute(status -> {
            LocalDateTime now = now();
            List<OutboxRow> selected = jdbc.query("SELECT o.internal_id, o.project_id, o.aggregate_reference, "
                            + "o.attempts, c.staging_token FROM storage_outbox o "
                            + "JOIN content_reference c ON c.project_id = o.project_id "
                            + "AND c.opaque_reference = o.aggregate_reference "
                            + "WHERE o.event_type = 'CONTENT_FINALIZE' AND o.status = 'PENDING' "
                            + "AND o.next_attempt_at <= ? AND (o.lease_until IS NULL OR o.lease_until <= ?) "
                            + "ORDER BY o.next_attempt_at, o.internal_id LIMIT ? FOR UPDATE SKIP LOCKED",
                    (result, row) -> new OutboxRow(
                            result.getBytes("internal_id"),
                            result.getString("project_id"),
                            result.getString("aggregate_reference"),
                            result.getString("staging_token"),
                            result.getInt("attempts")),
                    now, now, batchSize);
            for (OutboxRow row : selected) {
                jdbc.update("UPDATE storage_outbox SET lease_until = ? WHERE internal_id = ?",
                        local(clock.instant().plus(lease)), row.id());
            }
            return selected;
        });
        int completed = 0;
        for (OutboxRow row : rows == null ? List.<OutboxRow>of() : rows) {
            try {
                contentStore.finalizeContent(new ContentStore.StagedContent(
                        new ContentStore.ContentReference(row.reference()), row.stagingToken()));
                LocalDateTime now = now();
                transactions.executeWithoutResult(status -> {
                    jdbc.update("UPDATE content_reference SET status = 'AVAILABLE', available_at = ? "
                                    + "WHERE project_id = ? AND opaque_reference = ? AND status = 'STAGED'",
                            now, row.projectId(), row.reference());
                    jdbc.update("UPDATE storage_outbox SET status = 'COMPLETED', completed_at = ?, "
                                    + "lease_until = NULL WHERE project_id = ? AND internal_id = ?",
                            now, row.projectId(), row.id());
                });
                completed++;
            }
            catch (RuntimeException failure) {
                int attempts = row.attempts() + 1;
                String status = attempts >= maxAttempts ? "DEAD_LETTER" : "PENDING";
                jdbc.update("UPDATE storage_outbox SET status = ?, attempts = ?, next_attempt_at = ?, "
                                + "lease_until = NULL, last_error_code = 'CONTENT_FINALIZE_FAILED' "
                                + "WHERE project_id = ? AND internal_id = ?",
                        status, attempts, local(clock.instant().plusSeconds(30)), row.projectId(), row.id());
            }
        }
        return completed;
    }

    private LocalDateTime now() {
        return local(clock.instant());
    }

    private static LocalDateTime local(java.time.Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private record OutboxRow(
            byte[] id,
            String projectId,
            String reference,
            String stagingToken,
            int attempts) {
    }
}
