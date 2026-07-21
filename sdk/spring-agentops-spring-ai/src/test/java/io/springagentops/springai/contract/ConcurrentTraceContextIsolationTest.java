package io.springagentops.springai.contract;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.handler.DefaultTracingObservationHandler;
import io.micrometer.tracing.test.simple.SimpleTraceContext;
import io.micrometer.tracing.test.simple.SimpleTracer;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.internal.CompletedSpanRecord;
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

import static org.assertj.core.api.Assertions.assertThat;

final class ConcurrentTraceContextIsolationTest {

    private static final Instant OBSERVED_AT = Instant.parse("2026-07-21T00:00:00Z");
    private static final String GENERATED_TRACE_ID = "1".repeat(32);
    private static final String GENERATED_SPAN_ID = "2".repeat(16);

    @Test
    void concurrentModelAndToolObservationsKeepTheirOwnMicrometerContext() throws Exception {
        List<CompletedSpanRecord> records = Collections.synchronizedList(new ArrayList<>());
        SimpleTracer tracer = new SimpleTracer();
        ObservationRegistry registry = tracedRegistry(records, tracer, idsThatMustNotRun());

        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<ParentContext> modelParent = executor.submit(observeUnderParent(
                    tracer, "model-parent", "a".repeat(32), () -> observeChat(registry, "model-a")));
            Future<ParentContext> toolParent = executor.submit(observeUnderParent(
                    tracer, "tool-parent", "b".repeat(32), () -> observeTool(registry)));

            ParentContext expectedModelParent = modelParent.get();
            ParentContext expectedToolParent = toolParent.get();
            assertThat(records).hasSize(2);
            assertRecordUsesParent(recordOfType(records, "MODEL"), expectedModelParent);
            assertRecordUsesParent(recordOfType(records, "TOOL"), expectedToolParent);
        }
    }

    @Test
    void activeSpanWithoutTracingObservationHandlerBecomesTheParent() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        SimpleTracer tracer = new SimpleTracer();
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                records::add,
                fixedIds(),
                Clock.fixed(OBSERVED_AT, ZoneOffset.UTC),
                tracer));
        Span parent = tracer.nextSpan().name("manual-parent").start();
        ((SimpleTraceContext) parent.context()).setTraceId("c".repeat(32));
        ((SimpleTraceContext) parent.context()).setSampled(true);

        try (Tracer.SpanInScope ignored = tracer.withSpan(parent)) {
            observeChat(registry, "model-parented");
        }
        finally {
            parent.end();
        }

        assertThat(records).singleElement().satisfies(record -> {
            assertThat(record.traceId()).isEqualTo(parent.context().traceId());
            assertThat(record.spanId()).isEqualTo(GENERATED_SPAN_ID);
            assertThat(record.parentSpanId()).isEqualTo(parent.context().spanId());
            assertThat(record.traceFlags()).isEqualTo("01");
        });
    }

    @Test
    void noActiveContextCreatesAValidLocalRoot() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                records::add,
                fixedIds(),
                Clock.fixed(OBSERVED_AT, ZoneOffset.UTC)));

        observeChat(registry, "model-root");

        assertThat(records).singleElement().satisfies(record -> {
            assertThat(record.traceId()).isEqualTo(GENERATED_TRACE_ID);
            assertThat(record.spanId()).isEqualTo(GENERATED_SPAN_ID);
            assertThat(record.parentSpanId()).isNull();
            assertThat(record.traceFlags()).isEqualTo("01");
        });
    }

    @Test
    void streamingResponseIsRecordedOnlyOnceWithTheFinalCompletion() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        ObservationRegistry registry = ObservationRegistry.create();
        ObservationContentMapper contentMapper = ObservationContentMapper.enabled(candidate ->
                new RedactionResult.Captured(candidate.mediaType(), candidate.value()));
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                records::add,
                fixedIds(),
                Clock.fixed(OBSERVED_AT, ZoneOffset.UTC),
                contentMapper));
        ChatModelObservationContext context = chatContext("streaming-model");
        Observation observation = chatObservation(registry, context).start();

        context.setResponse(chatResponse("partial", "streaming-model"));
        assertThat(records).as("records after a streaming update").isEmpty();
        context.setResponse(chatResponse("final completion", "streaming-model"));
        assertThat(records).as("records before streaming completion").isEmpty();

        observation.stop();

        assertThat(records).singleElement().satisfies(record -> {
            assertThat(record.output().state()).isEqualTo("CAPTURED");
            assertThat(record.output().value()).isEqualTo("final completion");
        });
    }

    @Test
    void observationCanStopOnAnotherThreadWithoutLosingItsCapturedParent() throws Exception {
        List<CompletedSpanRecord> records = Collections.synchronizedList(new ArrayList<>());
        SimpleTracer tracer = new SimpleTracer();
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                records::add,
                fixedIds(),
                Clock.fixed(OBSERVED_AT, ZoneOffset.UTC),
                tracer));

        try (var starter = Executors.newSingleThreadExecutor();
                var stopper = Executors.newSingleThreadExecutor()) {
            StartedObservation started = starter.submit(() -> {
                Span parent = tracer.nextSpan().name("cross-thread-parent").start();
                ((SimpleTraceContext) parent.context()).setTraceId("d".repeat(32));
                ((SimpleTraceContext) parent.context()).setSampled(true);
                try (Tracer.SpanInScope ignored = tracer.withSpan(parent)) {
                    ChatModelObservationContext context = chatContext("cross-thread-model");
                    Observation observation = chatObservation(registry, context).start();
                    context.setResponse(chatResponse("output", "cross-thread-model"));
                    return new StartedObservation(
                            observation,
                            new ParentContext(
                                    parent.context().traceId(), parent.context().spanId()),
                            Thread.currentThread().threadId());
                }
                finally {
                    parent.end();
                }
            }).get();

            long stoppedOn = stopper.submit(() -> {
                started.observation().stop();
                return Thread.currentThread().threadId();
            }).get();

            assertThat(stoppedOn).isNotEqualTo(started.startedOn());
            assertRecordUsesParent(records.getFirst(), started.parent());
        }
    }

    private static ObservationRegistry tracedRegistry(
            List<CompletedSpanRecord> records,
            SimpleTracer tracer,
            TelemetryIdGenerator ids) {
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(
                new DefaultTracingObservationHandler(tracer));
        Clock clock = Clock.fixed(OBSERVED_AT, ZoneOffset.UTC);
        registry.observationConfig().observationHandler(
                new ChatModelObservationHandler(records::add, ids, clock, tracer));
        registry.observationConfig().observationHandler(
                new ToolCallingObservationHandler(records::add, ids, clock, tracer));
        return registry;
    }

    private static Callable<ParentContext> observeUnderParent(
            SimpleTracer tracer,
            String name,
            String traceId,
            Runnable observation) {
        return () -> {
            Span parent = tracer.nextSpan().name(name).start();
            ((SimpleTraceContext) parent.context()).setTraceId(traceId);
            ((SimpleTraceContext) parent.context()).setSampled(true);
            try (Tracer.SpanInScope ignored = tracer.withSpan(parent)) {
                observation.run();
                return new ParentContext(
                        parent.context().traceId(), parent.context().spanId());
            }
            finally {
                parent.end();
            }
        };
    }

    private static void observeChat(ObservationRegistry registry, String model) {
        ChatModelObservationContext context = chatContext(model);
        Observation observation = chatObservation(registry, context).start();
        context.setResponse(chatResponse("output", model));
        observation.stop();
    }

    private static ChatModelObservationContext chatContext(String model) {
        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel(model);
        return ChatModelObservationContext.builder()
                .prompt(new Prompt("input", options))
                .provider("test")
                .build();
    }

    private static Observation chatObservation(
            ObservationRegistry registry,
            ChatModelObservationContext context) {
        return ChatModelObservationDocumentation.CHAT_MODEL_OPERATION.observation(
                null,
                new DefaultChatModelObservationConvention(),
                () -> context,
                registry);
    }

    private static ChatResponse chatResponse(String output, String model) {
        return new ChatResponse(
                List.of(new Generation(new AssistantMessage(output))),
                ChatResponseMetadata.builder().model(model).build());
    }

    private static void observeTool(ObservationRegistry registry) {
        ToolDefinition definition = ToolDefinition.builder()
                .name("inventory_lookup")
                .description("looks up inventory")
                .inputSchema("{\"type\":\"object\"}")
                .build();
        ToolCallingObservationContext context = ToolCallingObservationContext.builder()
                .toolDefinition(definition)
                .toolCallArguments("{\"sku\":\"123\"}")
                .build();
        Observation observation = ToolCallingObservationDocumentation.TOOL_CALL.observation(
                null,
                new DefaultToolCallingObservationConvention(),
                () -> context,
                registry)
                .start();
        context.setToolCallResult("available");
        observation.stop();
    }

    private static CompletedSpanRecord recordOfType(
            List<CompletedSpanRecord> records,
            String type) {
        return records.stream()
                .filter(record -> type.equals(record.type()))
                .findFirst()
                .orElseThrow();
    }

    private static void assertRecordUsesParent(
            CompletedSpanRecord record,
            ParentContext parent) {
        assertThat(record.traceId()).isEqualTo(parent.traceId());
        assertThat(record.parentSpanId()).isEqualTo(parent.spanId());
        assertThat(record.spanId()).matches("[0-9a-f]{16}").isNotEqualTo(parent.spanId());
    }

    private static TelemetryIdGenerator fixedIds() {
        return new TelemetryIdGenerator() {
            @Override
            public String newTraceId() {
                return GENERATED_TRACE_ID;
            }

            @Override
            public String newSpanId() {
                return GENERATED_SPAN_ID;
            }

            @Override
            public String newIdempotencyKey() {
                return "3".repeat(32);
            }
        };
    }

    private static TelemetryIdGenerator idsThatMustNotRun() {
        return new TelemetryIdGenerator() {
            @Override
            public String newTraceId() {
                throw new AssertionError("Micrometer traceId was not reused");
            }

            @Override
            public String newSpanId() {
                throw new AssertionError("Micrometer spanId was not reused");
            }

            @Override
            public String newIdempotencyKey() {
                throw new AssertionError("Observation handler requested an export key");
            }
        };
    }

    private record ParentContext(String traceId, String spanId) {
    }

    private record StartedObservation(
            Observation observation,
            ParentContext parent,
            long startedOn) {
    }
}
