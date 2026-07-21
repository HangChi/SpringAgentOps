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
import org.springframework.ai.tool.observation.ToolCallingObservationContext;

public final class ToolCallingObservationHandler
        implements ObservationHandler<ToolCallingObservationContext> {

    private static final Object CAPTURE_STATE_KEY = ToolCallingObservationHandler.class.getName()
            + ".captureState";

    private final CompletedSpanSink sink;
    private final Clock clock;
    private final ObservationContentMapper contentMapper;
    private final ObservationTraceContextExtractor traceContextExtractor;

    public ToolCallingObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock) {
        this(sink, idGenerator, clock, ObservationContentMapper.disabled(), Tracer.NOOP);
    }

    public ToolCallingObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock,
            ObservationContentMapper contentMapper) {
        this(sink, idGenerator, clock, contentMapper, Tracer.NOOP);
    }

    public ToolCallingObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock,
            Tracer tracer) {
        this(sink, idGenerator, clock, ObservationContentMapper.disabled(), tracer);
    }

    public ToolCallingObservationHandler(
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
    public void onStart(ToolCallingObservationContext context) {
        TelemetryFailureBoundary.run(() -> {
            ObservationTraceContextExtractor.Snapshot traceContext =
                    traceContextExtractor.capture(context);
            context.put(CAPTURE_STATE_KEY, new CaptureState(traceContext, clock.instant()));
        });
    }

    @Override
    public void onStop(ToolCallingObservationContext context) {
        TelemetryFailureBoundary.run(() -> recordCompletedSpan(context));
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return context instanceof ToolCallingObservationContext;
    }

    private void recordCompletedSpan(ToolCallingObservationContext context) {
        CaptureState state = context.getRequired(CAPTURE_STATE_KEY);
        String toolName = context.getToolDefinition().name();
        ObservationStatusMapper.MappedStatus status = ObservationStatusMapper.from(context);
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("gen_ai.operation.name", "execute_tool");
        attributes.put("gen_ai.tool.name", toolName);
        if (status.errorType() != null) {
            attributes.put("error.type", status.errorType());
        }
        CaptureContent input = contentMapper.map(() -> candidate(
                ContentCandidate.Source.TOOL_ARGUMENTS,
                context.getToolCallArguments(),
                true));
        CaptureContent output = contentMapper.map(() -> candidate(
                ContentCandidate.Source.TOOL_RESULT,
                context.getToolCallResult(),
                looksLikeJson(context.getToolCallResult())));

        sink.accept(new CompletedSpanRecord(
                state.traceContext().traceId(),
                state.traceContext().spanId(),
                state.traceContext().parentSpanId(),
                state.traceContext().traceFlags(),
                "TOOL",
                "INTERNAL",
                "execute_tool " + toolName,
                state.startedAt(),
                clock.instant(),
                status.code(),
                status.errorType(),
                attributes,
                input,
                output));
    }

    private static ContentCandidate candidate(
            ContentCandidate.Source source,
            String value,
            boolean json) {
        if (value == null) {
            return null;
        }
        return new ContentCandidate(
                source,
                json ? ContentCandidate.Format.JSON : ContentCandidate.Format.TEXT,
                json ? "application/json" : "text/plain",
                value);
    }

    private static boolean looksLikeJson(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return (trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"));
    }

    private record CaptureState(
            ObservationTraceContextExtractor.Snapshot traceContext,
            Instant startedAt) {
    }
}
