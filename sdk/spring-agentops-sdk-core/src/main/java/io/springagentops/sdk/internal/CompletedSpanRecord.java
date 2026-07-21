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
        Map<String, Object> attributes,
        String inputState,
        String outputState) {

    public CompletedSpanRecord {
        attributes = Map.copyOf(attributes);
    }
}
