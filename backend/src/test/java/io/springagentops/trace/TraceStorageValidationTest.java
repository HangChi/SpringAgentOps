package io.springagentops.trace;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import io.springagentops.trace.internal.JdbcRequestIdempotencyStore;
import io.springagentops.trace.internal.JdbcTraceRetentionService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

final class TraceStorageValidationTest {

    @Test
    void databaseIdempotencyRejectsRetentionBelow24HoursBeforeAccessingJdbc() {
        JdbcRequestIdempotencyStore store = new JdbcRequestIdempotencyStore(
                mock(JdbcTemplate.class), mock(TransactionTemplate.class), Clock.systemUTC());

        assertThatThrownBy(() -> store.reserve(
                "project-alpha", "key", "0".repeat(64),
                Duration.ofHours(23), Duration.ofSeconds(30)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("24 hours");
    }

    @Test
    void retentionRejectsUnboundedBatchBeforeAccessingJdbc() {
        JdbcTraceRetentionService retention = new JdbcTraceRetentionService(
                mock(JdbcTemplate.class),
                mock(TransactionTemplate.class),
                mock(ContentStore.class),
                Clock.systemUTC());

        assertThatThrownBy(() -> retention.deleteExpiredTraces(
                "project-alpha", Instant.now(), 1_001))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1000");
    }
}
