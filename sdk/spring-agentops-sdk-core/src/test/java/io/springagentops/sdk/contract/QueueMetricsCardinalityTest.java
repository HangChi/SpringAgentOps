package io.springagentops.sdk.contract;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.QueueFullPolicy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class QueueMetricsCardinalityTest {

    private static final List<String> CANARIES = List.of(
            "trace-canary",
            "span-canary",
            "content-canary",
            "service-canary",
            "https://endpoint-canary.example",
            "exception-message-canary");

    @Test
    void metersContainOnlyApprovedNamesKeysAndEnumValues() {
        SimpleMeterRegistry oldestMeters = new SimpleMeterRegistry();
        SimpleMeterRegistry newestMeters = new SimpleMeterRegistry();
        exercise(oldestMeters, QueueFullPolicy.DROP_OLDEST, "oldest");
        exercise(newestMeters, QueueFullPolicy.DROP_NEWEST, "newest");

        List<Meter.Id> ids = java.util.stream.Stream.of(oldestMeters, newestMeters)
                .flatMap(registry -> registry.getMeters().stream())
                .map(Meter::getId)
                .toList();
        assertThat(ids).hasSize(8);
        assertThat(ids).allSatisfy(id -> {
            assertThat(id.getName()).isIn(
                    "springagentops.queue.size",
                    "springagentops.queue.dropped");
            if (id.getName().equals("springagentops.queue.size")) {
                assertThat(id.getTags()).isEmpty();
            }
            else {
                Map<String, String> tags = id.getTags().stream()
                        .collect(Collectors.toMap(
                                io.micrometer.core.instrument.Tag::getKey,
                                io.micrometer.core.instrument.Tag::getValue));
                assertThat(tags.keySet()).containsExactlyInAnyOrder("policy", "reason");
                assertThat(tags.get("policy")).isIn("DROP_OLDEST", "DROP_NEWEST");
                assertThat(tags.get("reason")).isIn(
                        "FULL", "CLOSED", "SHUTDOWN_TIMEOUT");
            }
        });

        Set<String> policies = ids.stream()
                .flatMap(id -> id.getTags().stream())
                .filter(tag -> tag.getKey().equals("policy"))
                .map(io.micrometer.core.instrument.Tag::getValue)
                .collect(Collectors.toSet());
        Set<String> reasons = ids.stream()
                .flatMap(id -> id.getTags().stream())
                .filter(tag -> tag.getKey().equals("reason"))
                .map(io.micrometer.core.instrument.Tag::getValue)
                .collect(Collectors.toSet());
        assertThat(policies).containsExactlyInAnyOrder("DROP_OLDEST", "DROP_NEWEST");
        assertThat(reasons).containsExactlyInAnyOrder(
                "FULL", "CLOSED", "SHUTDOWN_TIMEOUT");

        String identifiers = ids.toString();
        assertThat(CANARIES).allSatisfy(canary ->
                assertThat(identifiers).doesNotContain(canary));
    }

    private static void exercise(
            SimpleMeterRegistry meters,
            QueueFullPolicy policy,
            String suffix) {
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(1, policy, meters);
        queue.offer(record(suffix + "-first"));
        queue.offer(record(suffix + "-second"));
        queue.close();
        queue.offer(record(suffix + "-closed"));

        assertThat(meters.get("springagentops.queue.dropped")
                .tags("policy", policy.name(), "reason", "FULL")
                .counter().count()).isEqualTo(1.0);
        assertThat(meters.get("springagentops.queue.dropped")
                .tags("policy", policy.name(), "reason", "CLOSED")
                .counter().count()).isEqualTo(1.0);
    }

    private static CompletedSpanRecord record(String name) {
        return new CompletedSpanRecord(
                CANARIES.get(0),
                CANARIES.get(1),
                null,
                "01",
                "MODEL",
                "CLIENT",
                name,
                Instant.parse("2026-07-21T00:00:00Z"),
                Instant.parse("2026-07-21T00:00:01Z"),
                "ERROR",
                CANARIES.get(5),
                Map.of(
                        "service.name", CANARIES.get(3),
                        "endpoint", CANARIES.get(4)),
                CaptureContent.captured("text/plain", CANARIES.get(2)),
                CaptureContent.captured("text/plain", CANARIES.get(2)));
    }
}
