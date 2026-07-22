package io.springagentops.ingestion;

import java.time.Duration;

/** Fixed v1 contract limits plus bounded coordination timeouts. */
public record IngestionProperties(
        int maxCompressedBytes,
        int maxDecompressedBytes,
        int maxJsonDepth,
        int maxJsonTokens,
        Duration idempotencyRetention,
        Duration idempotencyLease,
        Duration replayWait) {

    public static IngestionProperties defaults() {
        return new IngestionProperties(
                2 * 1024 * 1024,
                10 * 1024 * 1024,
                64,
                250_000,
                Duration.ofHours(24),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5));
    }
}
