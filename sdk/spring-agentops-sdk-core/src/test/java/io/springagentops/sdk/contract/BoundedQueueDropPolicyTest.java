package io.springagentops.sdk.contract;

import java.time.Instant;
import java.util.Map;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.QueueOfferResult;
import io.springagentops.sdk.internal.QueueState;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class BoundedQueueDropPolicyTest {

    @Test
    void dropOldestDisplacesTheHeadAndCountsOneFullDrop() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                2, QueueFullPolicy.DROP_OLDEST, meters);

        assertThat(queue.offer(record("first"))).isEqualTo(QueueOfferResult.ENQUEUED);
        assertThat(queue.offer(record("second"))).isEqualTo(QueueOfferResult.ENQUEUED);
        assertThat(queue.offer(record("third")))
                .isEqualTo(QueueOfferResult.DROPPED_OLDEST);

        assertThat(queue.size()).isEqualTo(2);
        assertThat(meters.get("springagentops.queue.size").gauge().value())
                .isEqualTo(2.0);
        assertThat(queue.poll().name()).isEqualTo("second");
        assertThat(queue.poll().name()).isEqualTo("third");
        assertThat(dropCount(meters, "DROP_OLDEST", "FULL")).isEqualTo(1.0);
    }

    @Test
    void dropNewestRejectsTheCurrentRecordAndCountsOneFullDrop() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                2, QueueFullPolicy.DROP_NEWEST, meters);

        assertThat(queue.offer(record("first"))).isEqualTo(QueueOfferResult.ENQUEUED);
        assertThat(queue.offer(record("second"))).isEqualTo(QueueOfferResult.ENQUEUED);
        assertThat(queue.offer(record("third")))
                .isEqualTo(QueueOfferResult.DROPPED_NEWEST);

        assertThat(queue.size()).isEqualTo(2);
        assertThat(queue.poll().name()).isEqualTo("first");
        assertThat(queue.poll().name()).isEqualTo("second");
        assertThat(dropCount(meters, "DROP_NEWEST", "FULL")).isEqualTo(1.0);
    }

    @Test
    void closeRejectsOffersAndAllowsExistingRecordsToDrain() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                2, QueueFullPolicy.DROP_OLDEST, meters);
        queue.offer(record("first"));
        queue.offer(record("second"));

        queue.close();
        queue.close();

        assertThat(queue.state()).isEqualTo(QueueState.DRAINING);
        assertThat(queue.offer(record("third"))).isEqualTo(QueueOfferResult.CLOSED);
        assertThat(queue.poll().name()).isEqualTo("first");
        assertThat(queue.poll().name()).isEqualTo("second");
        assertThat(queue.state()).isEqualTo(QueueState.CLOSED);
        assertThat(queue.poll()).isNull();
        assertThat(queue.offer(record("fourth"))).isEqualTo(QueueOfferResult.CLOSED);
        assertThat(dropCount(meters, "DROP_OLDEST", "CLOSED")).isEqualTo(2.0);
    }

    private static double dropCount(
            SimpleMeterRegistry meters,
            String policy,
            String reason) {
        return meters.get("springagentops.queue.dropped")
                .tags("policy", policy, "reason", reason)
                .counter()
                .count();
    }

    static CompletedSpanRecord record(String name) {
        CaptureContent notCaptured = CaptureContent.notCaptured(
                RedactionResult.Reason.DISABLED);
        return new CompletedSpanRecord(
                "1".repeat(32),
                "2".repeat(16),
                null,
                "01",
                "MODEL",
                "CLIENT",
                name,
                Instant.parse("2026-07-21T00:00:00Z"),
                Instant.parse("2026-07-21T00:00:01Z"),
                "OK",
                null,
                Map.of(),
                notCaptured,
                notCaptured);
    }
}
