package io.springagentops.security;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ProjectEnvironment(
        UUID id, UUID projectId, String name, Instant createdAt, boolean archived) {

    public ProjectEnvironment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(createdAt, "createdAt");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
    }
}
