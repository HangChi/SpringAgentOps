package io.springagentops.sdk;

import java.time.Duration;

public record TransportResult(int statusCode, Duration retryAfter) {

    public TransportResult {
        if (statusCode < 100 || statusCode > 599) {
            throw new IllegalArgumentException("statusCode must be an HTTP status");
        }
        if (retryAfter != null && retryAfter.isNegative()) {
            throw new IllegalArgumentException("retryAfter must not be negative");
        }
    }

    public static TransportResult status(int statusCode) {
        return new TransportResult(statusCode, null);
    }

    public static TransportResult status(int statusCode, Duration retryAfter) {
        return new TransportResult(statusCode, retryAfter);
    }
}
