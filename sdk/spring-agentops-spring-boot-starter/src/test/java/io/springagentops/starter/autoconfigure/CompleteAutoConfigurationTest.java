package io.springagentops.starter.autoconfigure;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.springagentops.sdk.ExportRequest;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.TransportResult;
import io.springagentops.sdk.internal.BatchExportWorker;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.TelemetryRuntime;
import io.springagentops.springai.observation.ChatModelObservationHandler;
import io.springagentops.springai.observation.ToolCallingObservationHandler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

final class CompleteAutoConfigurationTest {

    @Test
    void enabledStarterAssemblesAndStartsTheCompleteRuntime() {
        RecordingTransport transport = new RecordingTransport();
        TelemetryIdGenerator ids = new FixedIds();

        runner().withBean(TraceTransport.class, () -> transport)
                .withBean(TelemetryIdGenerator.class, () -> ids)
                .run(context -> {
                    assertThat(context).hasSingleBean(BoundedTelemetryQueue.class);
                    assertThat(context).hasSingleBean(BatchExportWorker.class);
                    assertThat(context).hasSingleBean(TelemetryRuntime.class);
                    assertThat(context).hasSingleBean(ChatModelObservationHandler.class);
                    assertThat(context).hasSingleBean(ToolCallingObservationHandler.class);

                    context.getBean(BoundedTelemetryQueue.class).offer(record());
                    assertThat(transport.sent.await(2, TimeUnit.SECONDS)).isTrue();

                    ExportRequest request = transport.request.get();
                    assertThat(request.idempotencyKey()).isEqualTo("custom-batch-key1");
                    assertThat(request.contentEncoding()).isNull();
                    assertThat(new String(
                            request.uncompressedPayload(), StandardCharsets.UTF_8))
                            .contains(
                                    "\"serviceName\":\"checkout\"",
                                    "\"environment\":\"integration\"",
                                    "\"type\":\"MODEL\"");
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
                        "springagentops.environment=integration",
                        "springagentops.service-name=checkout",
                        "springagentops.export.interval=100ms",
                        "springagentops.export.gzip=false",
                        "springagentops.shutdown-timeout=1s");
    }

    private static CompletedSpanRecord record() {
        CaptureContent content = CaptureContent.notCaptured(
                RedactionResult.Reason.DISABLED);
        return new CompletedSpanRecord(
                "1".repeat(32),
                "2".repeat(16),
                null,
                "01",
                "MODEL",
                "CLIENT",
                "chat test",
                Instant.parse("2026-07-22T00:00:00Z"),
                Instant.parse("2026-07-22T00:00:01Z"),
                "OK",
                null,
                Map.of(
                        "gen_ai.operation.name", "chat",
                        "gen_ai.provider.name", "test",
                        "gen_ai.request.model", "test"),
                content,
                content);
    }

    private static final class RecordingTransport implements TraceTransport {

        private final CountDownLatch sent = new CountDownLatch(1);
        private final AtomicReference<ExportRequest> request = new AtomicReference<>();

        @Override
        public TransportResult send(ExportRequest request) {
            this.request.set(request);
            sent.countDown();
            return TransportResult.status(202);
        }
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
