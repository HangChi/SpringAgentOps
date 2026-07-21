package io.springagentops.sdk.internal;

public enum QueueOfferResult {
    ENQUEUED,
    DROPPED_OLDEST,
    DROPPED_NEWEST,
    CLOSED
}
