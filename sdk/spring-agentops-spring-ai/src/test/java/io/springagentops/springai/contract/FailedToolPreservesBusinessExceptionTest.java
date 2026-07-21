package io.springagentops.springai.contract;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.CompletedSpanSink;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import io.springagentops.springai.observation.ToolCallingObservationHandler;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.observation.DefaultToolCallingObservationConvention;
import org.springframework.ai.tool.observation.ToolCallingObservationContext;
import org.springframework.ai.tool.observation.ToolCallingObservationDocumentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

final class FailedToolPreservesBusinessExceptionTest {

    private static final Instant OBSERVED_AT = Instant.parse("2026-07-20T10:00:00Z");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String SPAN_ID = "3c2f159ae72e4f10";

    @Test
    void failedToolPreservesBusinessExceptionAndExportsSafeErrorSpan() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        CompletedSpanSink failingSink = record -> {
            records.add(record);
            throw new IllegalStateException("telemetry sink failure");
        };
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ToolCallingObservationHandler(
                failingSink, deterministicIds(), Clock.fixed(OBSERVED_AT, ZoneOffset.UTC)));

        ToolDefinition toolDefinition = ToolDefinition.builder()
                .name("inventory_lookup")
                .description("looks up inventory")
                .inputSchema("{\"type\":\"object\"}")
                .build();
        ToolCallingObservationContext context = ToolCallingObservationContext.builder()
                .toolDefinition(toolDefinition)
                .toolCallArguments("{\"sku\":\"secret-sku\"}")
                .build();
        Observation observation = ToolCallingObservationDocumentation.TOOL_CALL.observation(
                null,
                new DefaultToolCallingObservationConvention(),
                () -> context,
                registry);
        InventoryUnavailableException businessFailure =
                new InventoryUnavailableException("secret inventory outage");

        Throwable thrown = catchThrowable(() -> observation.observeChecked(
                (Observation.CheckedRunnable<InventoryUnavailableException>) () -> {
                    throw businessFailure;
                }));

        assertThat(thrown).isSameAs(businessFailure);
        assertThat(records).hasSize(1);
        byte[] payload = new TraceBatchJsonSerializer("springagentops-java", "0.0.1")
                .serialize(
                        OBSERVED_AT.plusSeconds(1),
                        new ResourceIdentity("checkout-api", "test", Map.of()),
                        records.get(0));
        var span = TraceSchemaAssertions.assertValid(payload).at("/traces/0/spans/0");

        assertThat(span.path("spanId").asText()).isEqualTo(SPAN_ID);
        assertThat(span.path("type").asText()).isEqualTo("TOOL");
        assertThat(span.path("kind").asText()).isEqualTo("INTERNAL");
        assertThat(span.path("status").path("code").asText()).isEqualTo("ERROR");
        assertThat(span.path("error").path("type").asText())
                .isEqualTo(InventoryUnavailableException.class.getName());
        assertThat(span.at("/attributes/error.type").asText())
                .isEqualTo(InventoryUnavailableException.class.getName());
        assertThat(span.at("/attributes/gen_ai.operation.name").asText())
                .isEqualTo("execute_tool");
        assertThat(span.at("/attributes/gen_ai.tool.name").asText())
                .isEqualTo("inventory_lookup");
        assertThat(span.at("/input/state").asText()).isEqualTo("NOT_CAPTURED");
        assertThat(span.at("/output/state").asText()).isEqualTo("NOT_CAPTURED");
        assertThat(span.path("error").path("message").isMissingNode()).isTrue();
        assertThat(span.toString()).doesNotContain(
                "secret-sku", "secret inventory outage", "telemetry sink failure");
    }

    private static TelemetryIdGenerator deterministicIds() {
        return new TelemetryIdGenerator() {
            @Override
            public String newTraceId() {
                return TRACE_ID;
            }

            @Override
            public String newSpanId() {
                return SPAN_ID;
            }

            @Override
            public String newIdempotencyKey() {
                return "ffeeddccbbaa99887766554433221100";
            }
        };
    }

    private static final class InventoryUnavailableException extends RuntimeException {

        private InventoryUnavailableException(String message) {
            super(message);
        }
    }
}
