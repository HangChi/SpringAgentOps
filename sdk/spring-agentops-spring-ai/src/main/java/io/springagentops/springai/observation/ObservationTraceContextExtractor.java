package io.springagentops.springai.observation;

import java.util.Objects;
import java.util.regex.Pattern;

import io.micrometer.observation.Observation;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.handler.TracingObservationHandler;
import io.springagentops.sdk.TelemetryIdGenerator;

final class ObservationTraceContextExtractor {

    private static final Pattern TRACE_ID = Pattern.compile("[0-9a-f]{32}");
    private static final Pattern SPAN_ID = Pattern.compile("[0-9a-f]{16}");

    private final TelemetryIdGenerator idGenerator;
    private final Tracer tracer;

    ObservationTraceContextExtractor(TelemetryIdGenerator idGenerator, Tracer tracer) {
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.tracer = Objects.requireNonNull(tracer, "tracer");
    }

    Snapshot capture(Observation.Context observationContext) {
        Span observationSpan = observationSpan(observationContext);
        if (observationSpan != null && valid(observationSpan.context())) {
            TraceContext context = observationSpan.context();
            return new Snapshot(
                    context.traceId(),
                    context.spanId(),
                    validSpanId(context.parentId()) ? context.parentId() : null,
                    traceFlags(context));
        }

        Span currentSpan = tracer.currentSpan();
        if (currentSpan != null && valid(currentSpan.context())) {
            TraceContext parent = currentSpan.context();
            return new Snapshot(
                    parent.traceId(),
                    requiredSpanId(idGenerator.newSpanId()),
                    parent.spanId(),
                    traceFlags(parent));
        }

        return new Snapshot(
                requiredTraceId(idGenerator.newTraceId()),
                requiredSpanId(idGenerator.newSpanId()),
                null,
                "01");
    }

    private static Span observationSpan(Observation.Context context) {
        TracingObservationHandler.TracingContext tracingContext =
                context.get(TracingObservationHandler.TracingContext.class);
        return tracingContext == null ? null : tracingContext.getSpan();
    }

    private static boolean valid(TraceContext context) {
        return context != null
                && validTraceId(context.traceId())
                && validSpanId(context.spanId());
    }

    private static boolean validTraceId(String value) {
        return value != null && TRACE_ID.matcher(value).matches() && !allZero(value);
    }

    private static boolean validSpanId(String value) {
        return value != null && SPAN_ID.matcher(value).matches() && !allZero(value);
    }

    private static boolean allZero(String value) {
        return value.chars().allMatch(character -> character == '0');
    }

    private static String requiredTraceId(String value) {
        if (!validTraceId(value)) {
            throw new IllegalStateException("TelemetryIdGenerator returned an invalid trace ID");
        }
        return value;
    }

    private static String requiredSpanId(String value) {
        if (!validSpanId(value)) {
            throw new IllegalStateException("TelemetryIdGenerator returned an invalid span ID");
        }
        return value;
    }

    private static String traceFlags(TraceContext context) {
        return Boolean.TRUE.equals(context.sampled()) ? "01" : "00";
    }

    record Snapshot(
            String traceId,
            String spanId,
            String parentSpanId,
            String traceFlags) {
    }
}
