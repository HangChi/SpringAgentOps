package io.springagentops.springai.contract;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.springagentops.sdk.ContentCandidate;
import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.DefaultContentRedactor;
import io.springagentops.sdk.internal.RedactionRules;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import io.springagentops.springai.observation.ChatModelObservationHandler;
import io.springagentops.springai.observation.ObservationContentMapper;
import io.springagentops.springai.observation.ToolCallingObservationHandler;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.observation.ChatModelObservationDocumentation;
import org.springframework.ai.chat.observation.DefaultChatModelObservationConvention;
import org.springframework.ai.chat.prompt.DefaultChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.observation.DefaultToolCallingObservationConvention;
import org.springframework.ai.tool.observation.ToolCallingObservationContext;
import org.springframework.ai.tool.observation.ToolCallingObservationDocumentation;

import static io.springagentops.sdk.ContentCandidate.Format.TEXT;
import static io.springagentops.sdk.ContentCandidate.Source.MODEL_INPUT;
import static io.springagentops.sdk.RedactionResult.Reason.DISABLED;
import static io.springagentops.sdk.RedactionResult.Reason.REDACTION_FAILED;
import static io.springagentops.sdk.RedactionResult.Reason.LIMIT_EXCEEDED;
import static org.assertj.core.api.Assertions.assertThat;

final class ContentRedactedBeforeQueueTest {

    private static final Instant OBSERVED_AT = Instant.parse("2026-07-20T10:00:00Z");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String SPAN_ID = "7a085853722dc6d2";
    private static final String CHAT_INPUT_SECRET = "Bearer chat-input-secret";
    private static final String CHAT_OUTPUT_SECRET = "Bearer chat-output-secret";
    private static final String TOOL_ARGUMENT_SECRET = "tool-password-secret";
    private static final String TOOL_RESULT_SECRET = "Bearer tool-result-secret";

    @Test
    void disabledCaptureDoesNotReadTheContentSupplier() {
        ObservationContentMapper mapper = ObservationContentMapper.disabled();

        CaptureContent content = mapper.map(() -> {
            throw new AssertionError("disabled capture read a sensitive accessor");
        });

        assertThat(content.state()).isEqualTo("NOT_CAPTURED");
        assertThat(content.reason()).isEqualTo(DISABLED);
        assertThat(content.value()).isNull();
    }

    @Test
    void defaultHandlersQueueOnlyNotCapturedContent() {
        ObservationResult observed = observeChatAndTool(null);
        List<CompletedSpanRecord> records = observed.records();

        assertThat(records).hasSize(2).allSatisfy(record -> {
            assertThat(record.input().state()).isEqualTo("NOT_CAPTURED");
            assertThat(record.input().value()).isNull();
            assertThat(record.output().state()).isEqualTo("NOT_CAPTURED");
            assertThat(record.output().value()).isNull();
        });
        assertCanariesAbsent(records, observed.processOutput(), new SimpleMeterRegistry());
    }

    @Test
    void enabledCaptureRedactsBeforeTheCompletedSpanSink() {
        ContentRedactor redactor = new DefaultContentRedactor(new RedactionRules(
                List.of("password"),
                List.of(),
                List.of(),
                List.of(),
                List.of("Bearer\\s+[A-Za-z0-9._-]+")));
        ObservationContentMapper mapper = ObservationContentMapper.enabled(redactor);

        CaptureContent direct = mapper.map(() -> new ContentCandidate(
                MODEL_INPUT, TEXT, "text/plain", CHAT_INPUT_SECRET));
        ObservationResult observed = observeChatAndTool(mapper);
        List<CompletedSpanRecord> records = observed.records();

        assertThat(direct.state()).isEqualTo("CAPTURED");
        assertThat(direct.value()).isEqualTo("[REDACTED]");
        assertThat(records).hasSize(2).allSatisfy(record -> {
            assertThat(record.input().state()).isEqualTo("CAPTURED");
            assertThat(record.output().state()).isEqualTo("CAPTURED");
            assertThat(record.input().value()).contains("[REDACTED]");
            assertThat(record.output().value()).contains("[REDACTED]");
        });
        assertThat(records.stream()
                .filter(record -> "TOOL".equals(record.type()))
                .findFirst().orElseThrow().input().value())
                .contains("\"safe\":\"visible\"");
        assertCanariesAbsent(records, observed.processOutput(), new SimpleMeterRegistry());
    }

    @Test
    void nonfatalRedactorErrorFailsClosedWithoutLeakingItsMessage() {
        String secret = "redactor-error-secret";
        ObservationContentMapper mapper = ObservationContentMapper.enabled(candidate -> {
            throw new AssertionError(secret);
        });

        CaptureContent content = mapper.map(() -> new ContentCandidate(
                MODEL_INPUT, TEXT, "text/plain", "safe input"));

        assertThat(content.state()).isEqualTo("NOT_CAPTURED");
        assertThat(content.reason()).isEqualTo(REDACTION_FAILED);
        assertThat(content.toString()).doesNotContain(secret);
    }

    @Test
    void capturedValueUsesTheExactSerializedContentLimit() {
        ObservationContentMapper mapper = ObservationContentMapper.enabled(
                candidate -> new RedactionResult.Captured(
                        candidate.mediaType(), candidate.value()));

        CaptureContent atLimit = mapper.map(() -> new ContentCandidate(
                MODEL_INPUT, TEXT, "text/plain", "x".repeat(65_534)));
        CaptureContent overLimit = mapper.map(() -> new ContentCandidate(
                MODEL_INPUT, TEXT, "text/plain", "x".repeat(65_535)));

        assertThat(atLimit.state()).isEqualTo("CAPTURED");
        assertThat(overLimit.state()).isEqualTo("NOT_CAPTURED");
        assertThat(overLimit.reason()).isEqualTo(LIMIT_EXCEEDED);
        assertThat(overLimit.value()).isNull();
    }

    private static ObservationResult observeChatAndTool(
            ObservationContentMapper contentMapper) {
        List<CompletedSpanRecord> records = new ArrayList<>();
        ObservationRegistry registry = ObservationRegistry.create();
        Clock clock = Clock.fixed(OBSERVED_AT, ZoneOffset.UTC);
        ChatModelObservationHandler chatHandler = contentMapper == null
                ? new ChatModelObservationHandler(records::add, deterministicIds(), clock)
                : new ChatModelObservationHandler(
                        records::add, deterministicIds(), clock, contentMapper);
        ToolCallingObservationHandler toolHandler = contentMapper == null
                ? new ToolCallingObservationHandler(records::add, deterministicIds(), clock)
                : new ToolCallingObservationHandler(
                        records::add, deterministicIds(), clock, contentMapper);
        registry.observationConfig().observationHandler(chatHandler);
        registry.observationConfig().observationHandler(toolHandler);

        ByteArrayOutputStream processOutput = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        try (PrintStream captured = new PrintStream(
                processOutput, true, java.nio.charset.StandardCharsets.UTF_8)) {
            System.setOut(captured);
            System.setErr(captured);
            observeChat(registry);
            observeTool(registry);
        }
        finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
        return new ObservationResult(
                List.copyOf(records),
                processOutput.toString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void observeChat(ObservationRegistry registry) {
        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel("gpt-4.1-mini");
        ChatModelObservationContext context = ChatModelObservationContext.builder()
                .prompt(new Prompt(CHAT_INPUT_SECRET, options))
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
                List.of(new Generation(new AssistantMessage(CHAT_OUTPUT_SECRET))),
                ChatResponseMetadata.builder().model("gpt-4.1-mini").build()));
        observation.stop();
    }

    private static void observeTool(ObservationRegistry registry) {
        ToolDefinition definition = ToolDefinition.builder()
                .name("inventory_lookup")
                .description("looks up inventory")
                .inputSchema("{\"type\":\"object\"}")
                .build();
        ToolCallingObservationContext context = ToolCallingObservationContext.builder()
                .toolDefinition(definition)
                .toolCallArguments("{\"password\":\"" + TOOL_ARGUMENT_SECRET
                        + "\",\"safe\":\"visible\"}")
                .build();
        Observation observation = ToolCallingObservationDocumentation.TOOL_CALL.observation(
                null,
                new DefaultToolCallingObservationConvention(),
                () -> context,
                registry)
                .start();
        context.setToolCallResult(TOOL_RESULT_SECRET);
        observation.stop();
    }

    private static void assertCanariesAbsent(
            List<CompletedSpanRecord> records,
            String processOutput,
            SimpleMeterRegistry meters) {
        TraceBatchJsonSerializer serializer =
                new TraceBatchJsonSerializer("springagentops-java", "0.0.1");
        StringBuilder telemetrySurfaces = new StringBuilder(records.toString());
        for (CompletedSpanRecord record : records) {
            byte[] payload = serializer.serialize(
                    OBSERVED_AT.plusSeconds(1),
                    new ResourceIdentity("checkout-api", "test", Map.of()),
                    record);
            TraceSchemaAssertions.assertValid(payload);
            telemetrySurfaces.append(new String(payload, java.nio.charset.StandardCharsets.UTF_8));
        }
        meters.getMeters().forEach(meter -> telemetrySurfaces
                .append(meter.getId().getName())
                .append(meter.getId().getTags()));
        telemetrySurfaces.append(processOutput);

        assertThat(telemetrySurfaces).doesNotContain(
                CHAT_INPUT_SECRET,
                CHAT_OUTPUT_SECRET,
                TOOL_ARGUMENT_SECRET,
                TOOL_RESULT_SECRET);
    }

    private record ObservationResult(
            List<CompletedSpanRecord> records,
            String processOutput) {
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
                return "abcdef0123456789abcdef0123456789";
            }
        };
    }
}
