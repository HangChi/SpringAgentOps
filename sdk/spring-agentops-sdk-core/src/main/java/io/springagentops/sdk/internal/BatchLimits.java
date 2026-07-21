package io.springagentops.sdk.internal;

public record BatchLimits(
        int maxTraces,
        int maxSpans,
        int maxContentBytes) {

    public static final int CONTRACT_MAX_TRACES = 100;
    public static final int CONTRACT_MAX_SPANS = 5_000;
    public static final int CONTRACT_MAX_SPANS_PER_TRACE = 1_000;
    public static final int CONTRACT_MAX_CONTENT_BYTES = 1_048_576;
    public static final int CONTRACT_MAX_PAYLOAD_BYTES = 10 * 1_048_576;

    public BatchLimits(int maxTraces, int maxSpans) {
        this(maxTraces, maxSpans, CONTRACT_MAX_CONTENT_BYTES);
    }

    public BatchLimits {
        if (maxTraces < 1 || maxTraces > CONTRACT_MAX_TRACES) {
            throw new IllegalArgumentException("maxTraces must satisfy the contract boundary");
        }
        if (maxSpans < 1 || maxSpans > CONTRACT_MAX_SPANS) {
            throw new IllegalArgumentException("maxSpans must satisfy the contract boundary");
        }
        if (maxContentBytes < 1 || maxContentBytes > CONTRACT_MAX_CONTENT_BYTES) {
            throw new IllegalArgumentException("maxContentBytes must satisfy the contract boundary");
        }
    }
}
