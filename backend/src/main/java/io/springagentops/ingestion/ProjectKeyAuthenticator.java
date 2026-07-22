package io.springagentops.ingestion;

import java.util.Objects;
import java.util.Optional;

/** Resolves a raw machine credential to its server-controlled Project scope. */
@FunctionalInterface
public interface ProjectKeyAuthenticator {

    Optional<AuthenticatedProject> authenticate(String rawApiKey);

    record AuthenticatedProject(String projectId) {
        public AuthenticatedProject {
            Objects.requireNonNull(projectId, "projectId");
            if (projectId.isBlank()) {
                throw new IllegalArgumentException("projectId must not be blank");
            }
        }
    }
}
