package io.springagentops.sdk.contract;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.springagentops.sdk.internal.SecureTelemetryIdGenerator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class SecureTelemetryIdGeneratorTest {

    @Test
    void generatesContractValidNonZeroIdentifiers() {
        SecureTelemetryIdGenerator generator = new SecureTelemetryIdGenerator();

        for (int sample = 0; sample < 1_000; sample++) {
            assertThat(generator.newTraceId())
                    .matches("[0-9a-f]{32}")
                    .isNotEqualTo("0".repeat(32));
            assertThat(generator.newSpanId())
                    .matches("[0-9a-f]{16}")
                    .isNotEqualTo("0".repeat(16));
            assertThat(generator.newIdempotencyKey())
                    .matches("[0-9a-f]{32}")
                    .isNotEqualTo("0".repeat(32));
        }
    }

    @Test
    void concurrentGenerationDoesNotShareMutableIdentifierState() throws Exception {
        SecureTelemetryIdGenerator generator = new SecureTelemetryIdGenerator();
        Set<String> traceIds = ConcurrentHashMap.newKeySet();
        Set<String> spanIds = ConcurrentHashMap.newKeySet();
        Set<String> keys = ConcurrentHashMap.newKeySet();
        int count = 10_000;

        try (var executor = Executors.newFixedThreadPool(8)) {
            for (int index = 0; index < count; index++) {
                executor.submit(() -> {
                    traceIds.add(generator.newTraceId());
                    spanIds.add(generator.newSpanId());
                    keys.add(generator.newIdempotencyKey());
                });
            }
            executor.shutdown();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(traceIds).hasSize(count);
        assertThat(spanIds).hasSize(count);
        assertThat(keys).hasSize(count);
    }
}
