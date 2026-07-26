package io.springagentops.security.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

import io.springagentops.security.RetentionCleaner;
import io.springagentops.security.RetentionCleanupResult;
import io.springagentops.security.RetentionResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Bounded cleanup for GitHub delivery idempotency records within one project. */
public final class JdbcGitHubDeliveryRetentionCleaner implements RetentionCleaner {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public JdbcGitHubDeliveryRetentionCleaner(
            JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    @Override
    public RetentionResource resource() {
        return RetentionResource.GITHUB_DELIVERY;
    }

    @Override
    public RetentionCleanupResult clean(String projectId, Instant cutoff, int batchSize) {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("projectId is required");
        }
        if (batchSize < 1 || batchSize > 1_000) {
            throw new IllegalArgumentException("batchSize must be between 1 and 1000");
        }
        Integer deleted = transactions.execute(status -> {
            List<String> deliveryIds = jdbc.query(
                    "SELECT d.delivery_id FROM pr_check_delivery d "
                            + "JOIN pr_check_execution e ON e.internal_id = d.execution_id "
                            + "WHERE e.project_id = ? AND d.created_at < ? "
                            + "ORDER BY d.created_at, d.delivery_id LIMIT ? FOR UPDATE SKIP LOCKED",
                    (result, row) -> result.getString(1),
                    projectId,
                    Timestamp.from(cutoff),
                    batchSize);
            int count = 0;
            for (String deliveryId : deliveryIds) {
                count += jdbc.update(
                        "DELETE FROM pr_check_delivery WHERE delivery_id = ?", deliveryId);
            }
            return count;
        });
        int count = deleted == null ? 0 : deleted;
        return new RetentionCleanupResult(count, count, 0);
    }
}
