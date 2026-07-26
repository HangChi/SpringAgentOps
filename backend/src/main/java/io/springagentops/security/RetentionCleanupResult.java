package io.springagentops.security;

public record RetentionCleanupResult(int selected, int deleted, int retryScheduled) {

    public RetentionCleanupResult {
        if (selected < 0 || deleted < 0 || retryScheduled < 0) {
            throw new IllegalArgumentException("retention counts must not be negative");
        }
        if (deleted + retryScheduled > selected) {
            throw new IllegalArgumentException(
                    "deleted and retry-scheduled counts must not exceed selected");
        }
    }
}
