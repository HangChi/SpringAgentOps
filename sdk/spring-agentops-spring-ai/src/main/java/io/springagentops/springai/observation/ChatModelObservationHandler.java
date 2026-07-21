package io.springagentops.springai.observation;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.springagentops.sdk.TelemetryIdGenerator;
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
    private final TelemetryIdGenerator idGenerator;
    private final Clock clock;

    public ChatModelObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void onStart(ChatModelObservationContext context) {
        TelemetryFailureBoundary.run(() -> context.put(CAPTURE_STATE_KEY, new CaptureState(
                idGenerator.newTraceId(),
                idGenerator.newSpanId(),
                clock.instant())));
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

        sink.accept(new CompletedSpanRecord(
                state.traceId(),
                state.spanId(),
                null,
                "01",
                "MODEL",
                "CLIENT",
                "chat " + requestModel,
                state.startedAt(),
                clock.instant(),
                status.code(),
                status.errorType(),
                attributes,
                "NOT_CAPTURED",
                "NOT_CAPTURED"));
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

    private record CaptureState(String traceId, String spanId, Instant startedAt) {
    }
}
