package io.springagentops.sdk.internal;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

public record RetryPolicy(
        int maxAttempts,
        Duration initialBackoff,
        Duration maxBackoff,
        double jitter) {

    public RetryPolicy {
        if (maxAttempts < 1 || maxAttempts > 10) {
            throw new IllegalArgumentException("maxAttempts must be between 1 and 10");
        }
        initialBackoff = requireRange(
                initialBackoff, Duration.ofMillis(10), Duration.ofMinutes(1),
                "initialBackoff");
        maxBackoff = requireRange(
                maxBackoff, initialBackoff, Duration.ofMinutes(5), "maxBackoff");
        if (jitter < 0 || jitter > 1 || !Double.isFinite(jitter)) {
            throw new IllegalArgumentException("jitter must be between 0 and 1");
        }
    }

    public Duration delayAfter(int failedAttempt, Duration retryAfter) {
        if (retryAfter != null) {
            return retryAfter.compareTo(maxBackoff) <= 0 ? retryAfter : maxBackoff;
        }
        long multiplier = 1L << Math.min(failedAttempt - 1, 30);
        long cappedMillis;
        try {
            cappedMillis = Math.min(
                    Math.multiplyExact(initialBackoff.toMillis(), multiplier),
                    maxBackoff.toMillis());
        }
        catch (ArithmeticException exception) {
            cappedMillis = maxBackoff.toMillis();
        }
        if (jitter == 0) {
            return Duration.ofMillis(cappedMillis);
        }
        double factor = ThreadLocalRandom.current().nextDouble(1 - jitter, 1 + jitter);
        long jitteredMillis = Math.max(0, Math.round(cappedMillis * factor));
        return Duration.ofMillis(Math.min(jitteredMillis, maxBackoff.toMillis()));
    }

    private static Duration requireRange(
            Duration value,
            Duration minimum,
            Duration maximum,
            String name) {
        Objects.requireNonNull(value, name);
        if (value.compareTo(minimum) < 0 || value.compareTo(maximum) > 0) {
            throw new IllegalArgumentException(name + " is outside the supported range");
        }
        return value;
    }
}
