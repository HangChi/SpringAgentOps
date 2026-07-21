package io.springagentops.sdk.internal;

import java.time.Instant;
import java.util.Objects;

public final class ExportBatch {

    private final String idempotencyKey;
    private final byte[] payload;
    private final int traceCount;
    private final int spanCount;
    private final int contentBytes;
    private final Instant createdAt;

    public ExportBatch(
            String idempotencyKey,
            byte[] payload,
            int traceCount,
            int spanCount,
            int contentBytes,
            Instant createdAt) {
        this.idempotencyKey = requireIdempotencyKey(idempotencyKey);
        this.payload = Objects.requireNonNull(payload, "payload").clone();
        this.traceCount = requirePositive(traceCount, "traceCount");
        this.spanCount = requirePositive(spanCount, "spanCount");
        if (contentBytes < 0 || contentBytes > BatchLimits.CONTRACT_MAX_CONTENT_BYTES) {
            throw new IllegalArgumentException("contentBytes must satisfy the contract boundary");
        }
        if (payload.length > BatchLimits.CONTRACT_MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("payload exceeds the contract boundary");
        }
        this.contentBytes = contentBytes;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public byte[] payload() {
        return payload.clone();
    }

    public int traceCount() {
        return traceCount;
    }

    public int spanCount() {
        return spanCount;
    }

    public int contentBytes() {
        return contentBytes;
    }

    public Instant createdAt() {
        return createdAt;
    }

    private static String requireIdempotencyKey(String key) {
        Objects.requireNonNull(key, "idempotencyKey");
        if (key.length() < 16 || key.length() > 128) {
            throw new IllegalArgumentException("idempotencyKey length is outside the contract boundary");
        }
        return key;
    }

    private static int requirePositive(int value, String name) {
        if (value < 1) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return value;
    }
}
