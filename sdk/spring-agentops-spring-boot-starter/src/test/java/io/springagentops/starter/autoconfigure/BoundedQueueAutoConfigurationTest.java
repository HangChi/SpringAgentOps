package io.springagentops.starter.autoconfigure;

import java.time.Instant;
import java.util.Map;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.QueueOfferResult;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

final class BoundedQueueAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SpringAgentOpsAutoConfiguration.class))
            .withPropertyValues(
                    "springagentops.enabled=true",
                    "springagentops.endpoint=https://collector.example/ingestion",
                    "springagentops.api-key=valid-api-key-123456",
                    "springagentops.environment=test",
                    "springagentops.service-name=checkout");

    @Test
    void enabledStarterCreatesTheDefaultQueueWithoutAPrivateRegistry() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(BoundedTelemetryQueue.class);
            assertThat(context).doesNotHaveBean(MeterRegistry.class);
            assertThat(context.getBean(BoundedTelemetryQueue.class).capacity()).isEqualTo(8192);
        });
    }

    @Test
    void enabledStarterCreatesConfiguredQueueAndUsesApplicationRegistry() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();

        runner.withBean(MeterRegistry.class, () -> meters)
                .withPropertyValues(
                        "springagentops.export.queue.capacity=2",
                        "springagentops.export.queue.full-policy=DROP_NEWEST")
                .run(context -> {
                    BoundedTelemetryQueue queue = context.getBean(
                            BoundedTelemetryQueue.class);
                    assertThat(queue.capacity()).isEqualTo(2);
                    queue.offer(record("first"));
                    queue.offer(record("second"));
                    assertThat(queue.offer(record("third")))
                            .isEqualTo(QueueOfferResult.DROPPED_NEWEST);
                    assertThat(meters.find("springagentops.queue.size").gauge()).isNotNull();
                });
    }

    @Test
    void invalidCapacityFailsWithSafePropertyOnly() {
        runner.withPropertyValues("springagentops.export.queue.capacity=0")
                .run(context -> assertThat(rootCause(context.getStartupFailure()))
                        .isInstanceOf(StarterConfigurationException.class)
                        .hasMessage("ST_CONFIG_RANGE: springagentops.export.queue.capacity"));
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable current = failure;
        while (current != null && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static CompletedSpanRecord record(String name) {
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
