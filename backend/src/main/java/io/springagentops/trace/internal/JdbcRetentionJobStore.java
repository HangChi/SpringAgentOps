package io.springagentops.trace.internal;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.trace.RetentionPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** MySQL SKIP LOCKED job leasing adapter. */
public final class JdbcRetentionJobStore implements RetentionPort {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public JdbcRetentionJobStore(JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    @Override
    public Optional<ClaimedJob> claim(String workerId, Instant now, Duration lease) {
        if (workerId == null || workerId.isBlank() || lease == null
                || lease.isZero() || lease.isNegative()) {
            throw new IllegalArgumentException("workerId and positive lease are required");
        }
        Optional<ClaimedJob> claimed = transactions.execute(status -> {
            List<JobRow> rows = jdbc.query("SELECT internal_id, job_type, project_id, cursor_value, attempts "
                            + "FROM retention_job WHERE status IN ('PENDING', 'RETRY') "
                            + "AND next_attempt_at <= ? AND (lease_until IS NULL OR lease_until <= ?) "
                            + "ORDER BY next_attempt_at, internal_id LIMIT 1 FOR UPDATE SKIP LOCKED",
                    (result, row) -> new JobRow(
                            result.getBytes("internal_id"),
                            result.getString("job_type"),
                            result.getString("project_id"),
                            result.getString("cursor_value"),
                            result.getInt("attempts")),
                    local(now), local(now));
            if (rows.isEmpty()) {
                return Optional.empty();
            }
            JobRow row = rows.getFirst();
            Instant leaseUntil = now.plus(lease);
            jdbc.update("UPDATE retention_job SET status = 'LEASED', attempts = attempts + 1, "
                            + "lease_until = ?, updated_at = ? WHERE internal_id = ?",
                    local(leaseUntil), local(now), row.id());
            return Optional.of(new ClaimedJob(
                    uuid(row.id()).toString(), row.type(), row.projectId(), row.cursor(),
                    row.attempts() + 1, leaseUntil));
        });
        return claimed == null ? Optional.empty() : claimed;
    }

    @Override
    public void complete(String jobId, String cursor, Instant completedAt) {
        requireUpdated(jdbc.update("UPDATE retention_job SET status = 'COMPLETED', cursor_value = ?, "
                        + "lease_until = NULL, updated_at = ? WHERE internal_id = ? AND status = 'LEASED'",
                cursor, local(completedAt), bytes(jobId)));
    }

    @Override
    public void fail(String jobId, String errorCode, Instant retryAt) {
        if (errorCode == null || !errorCode.matches("[A-Z0-9_]{1,64}")) {
            throw new IllegalArgumentException("bounded errorCode is required");
        }
        requireUpdated(jdbc.update("UPDATE retention_job SET status = 'RETRY', last_error_code = ?, "
                        + "next_attempt_at = ?, lease_until = NULL, updated_at = ? "
                        + "WHERE internal_id = ? AND status = 'LEASED'",
                errorCode, local(retryAt), local(retryAt), bytes(jobId)));
    }

    private static void requireUpdated(int count) {
        if (count != 1) {
            throw new IllegalStateException("retention job is absent or no longer leased");
        }
    }

    private static LocalDateTime local(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static byte[] bytes(String value) {
        UUID uuid = UUID.fromString(value);
        return ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits())
                .array();
    }

    private static UUID uuid(byte[] value) {
        ByteBuffer buffer = ByteBuffer.wrap(value);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private record JobRow(byte[] id, String type, String projectId, String cursor, int attempts) {
    }
}
