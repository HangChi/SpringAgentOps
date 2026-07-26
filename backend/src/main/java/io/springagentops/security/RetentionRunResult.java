package io.springagentops.security;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record RetentionRunResult(
        UUID id,
        UUID projectId,
        Instant startedAt,
        Instant completedAt,
        Status status,
        int selected,
        int deleted,
        int retryScheduled) {

    public RetentionRunResult {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(completedAt, "completedAt");
        Objects.requireNonNull(status, "status");
        if (selected < 0 || deleted < 0 || retryScheduled < 0) {
            throw new IllegalArgumentException("retention counts must not be negative");
        }
    }

    public enum Status {
        COMPLETED
    }
}
