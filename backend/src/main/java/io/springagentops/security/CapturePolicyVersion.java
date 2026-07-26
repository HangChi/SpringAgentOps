package io.springagentops.security;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record CapturePolicyVersion(
        UUID id,
        UUID projectId,
        long version,
        boolean captureEnabled,
        List<String> fixedKeys,
        List<String> regexes,
        Instant createdAt,
        String createdBy) {

    public CapturePolicyVersion {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(projectId, "projectId");
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        fixedKeys = List.copyOf(fixedKeys);
        regexes = List.copyOf(regexes);
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(createdBy, "createdBy");
    }
}
