package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;
import java.util.UUID;

/** Authenticated user together with one server-resolved Project membership. */
public record ProjectPrincipal(String userId, UUID projectId, ProjectRole role)
        implements Principal {

    public ProjectPrincipal {
        requireText(userId, "userId");
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(role, "role");
    }

    @Override
    public String getName() {
        return userId;
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
