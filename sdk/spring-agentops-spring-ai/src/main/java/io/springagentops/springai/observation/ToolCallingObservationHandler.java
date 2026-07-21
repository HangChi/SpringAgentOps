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
import org.springframework.ai.tool.observation.ToolCallingObservationContext;

public final class ToolCallingObservationHandler
        implements ObservationHandler<ToolCallingObservationContext> {

    private static final Object CAPTURE_STATE_KEY = ToolCallingObservationHandler.class.getName()
            + ".captureState";

    private final CompletedSpanSink sink;
    private final TelemetryIdGenerator idGenerator;
    private final Clock clock;

    public ToolCallingObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void onStart(ToolCallingObservationContext context) {
        TelemetryFailureBoundary.run(() -> context.put(CAPTURE_STATE_KEY, new CaptureState(
                idGenerator.newTraceId(),
                idGenerator.newSpanId(),
                clock.instant())));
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

        sink.accept(new CompletedSpanRecord(
                state.traceId(),
                state.spanId(),
                null,
                "01",
                "TOOL",
                "INTERNAL",
                "execute_tool " + toolName,
                state.startedAt(),
                clock.instant(),
                status.code(),
                status.errorType(),
                attributes,
                "NOT_CAPTURED",
                "NOT_CAPTURED"));
    }

    private record CaptureState(String traceId, String spanId, Instant startedAt) {
    }
}
