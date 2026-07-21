package io.springagentops.springai.observation;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.tracing.Tracer;
import io.springagentops.sdk.ContentCandidate;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.CompletedSpanSink;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.observation.ChatModelObservationContext;

public final class ChatModelObservationHandler
        implements ObservationHandler<ChatModelObservationContext> {

    private static final Object CAPTURE_STATE_KEY = ChatModelObservationHandler.class.getName()
            + ".captureState";

    private final CompletedSpanSink sink;
    private final Clock clock;
    private final ObservationContentMapper contentMapper;
    private final ObservationTraceContextExtractor traceContextExtractor;

    public ChatModelObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock) {
        this(sink, idGenerator, clock, ObservationContentMapper.disabled(), Tracer.NOOP);
    }

    public ChatModelObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock,
            ObservationContentMapper contentMapper) {
        this(sink, idGenerator, clock, contentMapper, Tracer.NOOP);
    }

    public ChatModelObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock,
            Tracer tracer) {
        this(sink, idGenerator, clock, ObservationContentMapper.disabled(), tracer);
    }

    public ChatModelObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock,
            ObservationContentMapper contentMapper,
            Tracer tracer) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.contentMapper = Objects.requireNonNull(contentMapper, "contentMapper");
        this.traceContextExtractor = new ObservationTraceContextExtractor(idGenerator, tracer);
    }

    @Override
    public void onStart(ChatModelObservationContext context) {
        TelemetryFailureBoundary.run(() -> {
            ObservationTraceContextExtractor.Snapshot traceContext =
                    traceContextExtractor.capture(context);
            context.put(CAPTURE_STATE_KEY, new CaptureState(traceContext, clock.instant()));
        });
    }

    @Override
    public void onStop(ChatModelObservationContext context) {
        TelemetryFailureBoundary.run(() -> recordCompletedSpan(context));
    }

    private void recordCompletedSpan(ChatModelObservationContext context) {
        CaptureState state = context.getRequired(CAPTURE_STATE_KEY);
        String requestModel = context.getRequest().getOptions().getModel();
        ObservationStatusMapper.MappedStatus status = ObservationStatusMapper.from(context);
        Map<String, Object> attributes = attributes(context, requestModel);
        if (status.errorType() != null) {
            attributes.put("error.type", status.errorType());
        }
        CaptureContent input = contentMapper.map(() -> new ContentCandidate(
                ContentCandidate.Source.MODEL_INPUT,
                ContentCandidate.Format.TEXT,
                "text/plain",
                context.getRequest().getContents()));
        CaptureContent output = contentMapper.map(() -> {
            if (context.getResponse() == null || context.getResponse().getResults().isEmpty()) {
                return null;
            }
            String value = context.getResponse().getResults().stream()
                    .map(result -> result.getOutput().getText())
                    .filter(Objects::nonNull)
                    .collect(java.util.stream.Collectors.joining("\n"));
            return new ContentCandidate(
                    ContentCandidate.Source.MODEL_OUTPUT,
                    ContentCandidate.Format.TEXT,
                    "text/plain",
                    value);
        });

        sink.accept(new CompletedSpanRecord(
                state.traceContext().traceId(),
                state.traceContext().spanId(),
                state.traceContext().parentSpanId(),
                state.traceContext().traceFlags(),
                "MODEL",
                "CLIENT",
                "chat " + requestModel,
                state.startedAt(),
                clock.instant(),
                status.code(),
                status.errorType(),
                attributes,
                input,
                output));
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return context instanceof ChatModelObservationContext;
    }

    private static Map<String, Object> attributes(
            ChatModelObservationContext context,
            String requestModel) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("gen_ai.operation.name", "chat");
        attributes.put("gen_ai.provider.name", context.getOperationMetadata().provider());
        attributes.put("gen_ai.request.model", requestModel);

        if (context.getResponse() != null) {
            ChatResponseMetadata metadata = context.getResponse().getMetadata();
            if (metadata != null) {
                putIfPresent(attributes, "gen_ai.response.model", metadata.getModel());
                addUsage(attributes, metadata.getUsage());
            }
        }
        return attributes;
    }

    private static void addUsage(Map<String, Object> attributes, Usage usage) {
        if (usage == null) {
            return;
        }
        putIfPresent(attributes, "gen_ai.usage.input_tokens", usage.getPromptTokens());
        putIfPresent(attributes, "gen_ai.usage.output_tokens", usage.getCompletionTokens());
    }

    private static void putIfPresent(Map<String, Object> attributes, String name, Object value) {
        if (value != null && (!(value instanceof String text) || !text.isBlank())) {
            attributes.put(name, value);
        }
    }

    private record CaptureState(
            ObservationTraceContextExtractor.Snapshot traceContext,
            Instant startedAt) {
    }
}
