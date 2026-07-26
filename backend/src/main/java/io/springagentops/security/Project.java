package io.springagentops.security;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Project(
        UUID id,
        String organizationId,
        String name,
        State state,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    public enum State {
        ACTIVE,
        ARCHIVED
    }

    public Project {
        Objects.requireNonNull(id, "id");
        requireText(organizationId, "organizationId");
        requireText(name, "name");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
