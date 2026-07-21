package io.springagentops.sdk;

public interface TelemetryIdGenerator {

    String newTraceId();

    String newSpanId();

    String newIdempotencyKey();
}
