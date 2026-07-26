package io.springagentops.security;

import java.util.Objects;
import java.util.UUID;

public record ProjectKeyAuthentication(UUID projectId, UUID apiKeyId) {
    public ProjectKeyAuthentication {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(apiKeyId, "apiKeyId");
    }
}
