package io.springagentops.sdk.internal;

import java.time.Instant;
import java.util.Map;

public record CompletedSpanRecord(
        String traceId,
        String spanId,
        String parentSpanId,
        String traceFlags,
        String type,
        String kind,
        String name,
        Instant startedAt,
        Instant endedAt,
        String status,
        String errorType,
        Map<String, Object> attributes,
        CaptureContent input,
        CaptureContent output) {

    public CompletedSpanRecord {
        attributes = Map.copyOf(attributes);
        boolean error = "ERROR".equals(status);
        if (error && (errorType == null || errorType.isBlank())) {
            throw new IllegalArgumentException("errorType is required for ERROR status");
        }
        if (!error && errorType != null) {
            throw new IllegalArgumentException("errorType is only allowed for ERROR status");
        }
    }
}
