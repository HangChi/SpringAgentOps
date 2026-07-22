package io.springagentops.starter.acceptance;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class SynchronousPathPerformanceAcceptanceIT {

    @Test
    void incrementalObservationOverheadStaysWithinBudget() {
        SynchronousPathProbe.Measurement result = SynchronousPathProbe.measure(2_000, 10_000);

        System.out.printf(
                "Synchronous path acceptance: samples=%d, p95=%d us, p99=%d us%n",
                result.sampleCount(),
                TimeUnit.NANOSECONDS.toMicros(result.p95Nanos()),
                TimeUnit.NANOSECONDS.toMicros(result.p99Nanos()));
        assertThat(result.p95Nanos())
                .as("incremental P95 for %s samples", result.sampleCount())
                .isLessThanOrEqualTo(1_000_000L);
        assertThat(result.p99Nanos())
                .as("incremental P99 for %s samples", result.sampleCount())
                .isLessThanOrEqualTo(5_000_000L);
    }

    @Test
    void blockedTransportNeverBlocksTheBusinessThread() throws Exception {
        SynchronousPathProbe.BlockingResult result =
                SynchronousPathProbe.probeBlockedTransport();

        assertThat(result.businessCompletedWithinBudget()).isTrue();
        assertThat(result.transportThread()).startsWith("springagentops-export");
        assertThat(result.transportThread()).isNotEqualTo(result.businessThread());
        assertThat(result.businessThread()).startsWith("acceptance-business");
    }
}
