package io.springagentops.starter.autoconfigure;

import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.TransportResult;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

final class CustomBeansBackOffDefaultsTest {

    @Test
    void enabledStarterCreatesOneDefaultForEveryPublicExtensionPoint() {
        runner().run(context -> {
            assertThat(context).hasSingleBean(ContentRedactor.class);
            assertThat(context).hasSingleBean(TraceTransport.class);
            assertThat(context).hasSingleBean(TelemetryIdGenerator.class);
        });
    }

    @Test
    void customRedactorMakesOnlyTheDefaultRedactorBackOff() {
        ContentRedactor custom = candidate -> new RedactionResult.NotCaptured(
                RedactionResult.Reason.DISABLED);

        runner().withBean(ContentRedactor.class, () -> custom)
                .run(context -> {
                    assertThat(context.getBean(ContentRedactor.class)).isSameAs(custom);
                    assertThat(context).hasSingleBean(TraceTransport.class);
                    assertThat(context).hasSingleBean(TelemetryIdGenerator.class);
                });
    }

    @Test
    void customTransportMakesOnlyTheDefaultTransportBackOff() {
        TraceTransport custom = request -> TransportResult.status(202);

        runner().withBean(TraceTransport.class, () -> custom)
                .run(context -> {
                    assertThat(context.getBean(TraceTransport.class)).isSameAs(custom);
                    assertThat(context).hasSingleBean(ContentRedactor.class);
                    assertThat(context).hasSingleBean(TelemetryIdGenerator.class);
                });
    }

    @Test
    void customIdGeneratorMakesOnlyTheDefaultGeneratorBackOff() {
        TelemetryIdGenerator custom = new FixedIds();

        runner().withBean(TelemetryIdGenerator.class, () -> custom)
                .run(context -> {
                    assertThat(context.getBean(TelemetryIdGenerator.class)).isSameAs(custom);
                    assertThat(context).hasSingleBean(ContentRedactor.class);
                    assertThat(context).hasSingleBean(TraceTransport.class);
                });
    }

    @Test
    void allCustomExtensionBeansAreUsedTogetherWithoutDuplicates() {
        ContentRedactor redactor = candidate -> new RedactionResult.NotCaptured(
                RedactionResult.Reason.DISABLED);
        TraceTransport transport = request -> TransportResult.status(202);
        TelemetryIdGenerator ids = new FixedIds();

        runner().withBean(ContentRedactor.class, () -> redactor)
                .withBean(TraceTransport.class, () -> transport)
                .withBean(TelemetryIdGenerator.class, () -> ids)
                .run(context -> {
                    assertThat(context.getBean(ContentRedactor.class)).isSameAs(redactor);
                    assertThat(context.getBean(TraceTransport.class)).isSameAs(transport);
                    assertThat(context.getBean(TelemetryIdGenerator.class)).isSameAs(ids);
                });
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        SpringAgentOpsAutoConfiguration.class))
                .withPropertyValues(
                        "springagentops.enabled=true",
                        "springagentops.endpoint=https://collector.example/ingestion",
                        "springagentops.api-key=valid-api-key-123456",
                        "springagentops.environment=test",
                        "springagentops.service-name=checkout",
                        "springagentops.export.interval=100ms",
                        "springagentops.shutdown-timeout=200ms");
    }

    private static final class FixedIds implements TelemetryIdGenerator {

        @Override
        public String newTraceId() {
            return "a".repeat(32);
        }

        @Override
        public String newSpanId() {
            return "b".repeat(16);
        }

        @Override
        public String newIdempotencyKey() {
            return "custom-batch-key1";
        }
    }
}
