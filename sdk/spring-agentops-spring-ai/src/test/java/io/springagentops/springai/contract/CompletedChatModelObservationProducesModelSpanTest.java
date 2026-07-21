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
import io.springagentops.springai.observation.ChatModelObservationHandler;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.observation.ChatModelObservationConvention;
import org.springframework.ai.chat.observation.ChatModelObservationDocumentation;
import org.springframework.ai.chat.observation.DefaultChatModelObservationConvention;
import org.springframework.ai.chat.prompt.DefaultChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

final class CompletedChatModelObservationProducesModelSpanTest {

    private static final Instant OBSERVED_AT = Instant.parse("2026-07-20T10:00:00Z");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String SPAN_ID = "00f067aa0ba902b7";

    @Test
    void completedChatModelObservationProducesOneSchemaValidModelSpan() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        CompletedSpanSink sink = records::add;
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                sink, deterministicIds(), Clock.fixed(OBSERVED_AT, ZoneOffset.UTC)));

        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel("gpt-4.1-mini");
        ChatModelObservationContext context = ChatModelObservationContext.builder()
                .prompt(new Prompt("secret prompt", options))
                .provider("openai")
                .build();

        ChatModelObservationConvention customConvention = null;
        Observation observation = ChatModelObservationDocumentation.CHAT_MODEL_OPERATION
                .observation(
                        customConvention,
                        new DefaultChatModelObservationConvention(),
                        () -> context,
                        registry)
                .start();
        context.setResponse(new ChatResponse(
                List.of(new Generation(new AssistantMessage("secret completion"))),
                ChatResponseMetadata.builder()
                        .id("response-1")
                        .model("gpt-4.1-mini-2026-04-14")
                        .usage(new DefaultUsage(128, 42, 170))
                        .build()));

        assertThat(records).as("records before Observation stop").isEmpty();
        observation.stop();

        assertThat(records).hasSize(1);
        byte[] payload = new TraceBatchJsonSerializer("springagentops-java", "0.0.1")
                .serialize(
                        OBSERVED_AT.plusSeconds(1),
                        new ResourceIdentity("checkout-api", "test", Map.of()),
                        records.get(0));
        var batch = TraceSchemaAssertions.assertValid(payload);
        var span = batch.at("/traces/0/spans/0");

        assertThat(batch.at("/traces/0/traceId").asText()).isEqualTo(TRACE_ID);
        assertThat(span.path("spanId").asText()).isEqualTo(SPAN_ID);
        assertThat(span.path("type").asText()).isEqualTo("MODEL");
        assertThat(span.path("kind").asText()).isEqualTo("CLIENT");
        assertThat(span.path("status").path("code").asText()).isEqualTo("OK");
        assertThat(span.path("startedAt").asText()).isEqualTo("2026-07-20T10:00:00Z");
        assertThat(span.path("endedAt").asText()).isEqualTo("2026-07-20T10:00:00Z");
        assertThat(span.at("/attributes/gen_ai.operation.name").asText()).isEqualTo("chat");
        assertThat(span.at("/attributes/gen_ai.provider.name").asText()).isEqualTo("openai");
        assertThat(span.at("/attributes/gen_ai.request.model").asText())
                .isEqualTo("gpt-4.1-mini");
        assertThat(span.at("/attributes/gen_ai.response.model").asText())
                .isEqualTo("gpt-4.1-mini-2026-04-14");
        assertThat(span.at("/attributes/gen_ai.usage.input_tokens").asInt()).isEqualTo(128);
        assertThat(span.at("/attributes/gen_ai.usage.output_tokens").asInt()).isEqualTo(42);
        assertThat(span.at("/attributes/gen_ai.usage.total_tokens").isMissingNode()).isTrue();
        assertThat(span.at("/input/state").asText()).isEqualTo("NOT_CAPTURED");
        assertThat(span.at("/output/state").asText()).isEqualTo("NOT_CAPTURED");
        assertThat(span.toString()).doesNotContain("secret prompt", "secret completion");
    }

    @Test
    void missingOptionalResponseMetadataIsOmitted() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                records::add, deterministicIds(), Clock.fixed(OBSERVED_AT, ZoneOffset.UTC)));

        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel("gpt-4.1-mini");
        ChatModelObservationContext context = ChatModelObservationContext.builder()
                .prompt(new Prompt("secret prompt", options))
                .provider("openai")
                .build();
        Observation observation = ChatModelObservationDocumentation.CHAT_MODEL_OPERATION
                .observation(
                        null,
                        new DefaultChatModelObservationConvention(),
                        () -> context,
                        registry)
                .start();
        context.setResponse(new ChatResponse(
                List.of(new Generation(new AssistantMessage("secret completion"))),
                ChatResponseMetadata.builder()
                        .id("response-2")
                        .usage(missingUsage())
                        .build()));

        observation.stop();

        assertThat(records).hasSize(1);
        byte[] payload = new TraceBatchJsonSerializer("springagentops-java", "0.0.1")
                .serialize(
                        OBSERVED_AT.plusSeconds(1),
                        new ResourceIdentity("checkout-api", "test", Map.of()),
                        records.get(0));
        var span = TraceSchemaAssertions.assertValid(payload).at("/traces/0/spans/0");

        assertThat(span.at("/attributes/gen_ai.operation.name").asText()).isEqualTo("chat");
        assertThat(span.at("/attributes/gen_ai.request.model").asText())
                .isEqualTo("gpt-4.1-mini");
        assertThat(span.at("/attributes/gen_ai.response.model").isMissingNode()).isTrue();
        assertThat(span.at("/attributes/gen_ai.usage.input_tokens").isMissingNode()).isTrue();
        assertThat(span.at("/attributes/gen_ai.usage.output_tokens").isMissingNode()).isTrue();
        assertThat(span.toString()).doesNotContain("secret prompt", "secret completion");
    }

    @Test
    void telemetrySinkFailureDoesNotEscapeCompletedChatObservation() {
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                record -> {
                    throw new IllegalStateException("telemetry sink failure");
                },
                deterministicIds(),
                Clock.fixed(OBSERVED_AT, ZoneOffset.UTC)));

        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel("gpt-4.1-mini");
        ChatModelObservationContext context = ChatModelObservationContext.builder()
                .prompt(new Prompt("secret prompt", options))
                .provider("openai")
                .build();
        Observation observation = ChatModelObservationDocumentation.CHAT_MODEL_OPERATION
                .observation(
                        null,
                        new DefaultChatModelObservationConvention(),
                        () -> context,
                        registry)
                .start();
        context.setResponse(new ChatResponse(
                List.of(new Generation(new AssistantMessage("secret completion"))),
                ChatResponseMetadata.builder()
                        .model("gpt-4.1-mini-2026-04-14")
                        .build()));

        assertThatCode(observation::stop).doesNotThrowAnyException();
    }

    private static Usage missingUsage() {
        return new Usage() {
            @Override
            public Integer getPromptTokens() {
                return null;
            }

            @Override
            public Integer getCompletionTokens() {
                return null;
            }

            @Override
            public Object getNativeUsage() {
                return null;
            }
        };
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
                return "00112233445566778899aabbccddeeff";
            }
        };
    }
}
