package io.springagentops.security;

import java.util.Objects;
import java.util.Optional;

import io.springagentops.ingestion.ProjectKeyAuthenticator;

/** Adapts the security module's hashed key authentication to machine ingestion. */
public final class ApiKeyProjectAuthenticator implements ProjectKeyAuthenticator {

    private final ApiKeyService apiKeys;
    private final ProjectSlugDirectory slugs;

    public ApiKeyProjectAuthenticator(ApiKeyService apiKeys, ProjectSlugDirectory slugs) {
        this.apiKeys = Objects.requireNonNull(apiKeys, "apiKeys");
        this.slugs = Objects.requireNonNull(slugs, "slugs");
    }

    /** Backward-compatible adapter for isolated unit tests without a slug directory. */
    public ApiKeyProjectAuthenticator(ApiKeyService apiKeys) {
        this(apiKeys, new ProjectSlugDirectory() {
            public Optional<java.util.UUID> resolve(String slug) { return Optional.empty(); }
            public Optional<String> slug(java.util.UUID projectId) { return Optional.of(projectId.toString()); }
            public void link(String slug, java.util.UUID projectId) { }
        });
    }

    @Override
    public Optional<AuthenticatedProject> authenticate(String rawApiKey) {
        return apiKeys.authenticate(rawApiKey)
                .flatMap(authentication -> slugs.slug(authentication.projectId()))
                .map(AuthenticatedProject::new);
    }
}
