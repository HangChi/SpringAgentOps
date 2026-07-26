package io.springagentops.security;

import java.util.Objects;
import java.util.Optional;

import io.springagentops.ingestion.ProjectKeyAuthenticator;

/** Adapts the security module's hashed key authentication to machine ingestion. */
public final class ApiKeyProjectAuthenticator implements ProjectKeyAuthenticator {

    private final ApiKeyService apiKeys;

    public ApiKeyProjectAuthenticator(ApiKeyService apiKeys) {
        this.apiKeys = Objects.requireNonNull(apiKeys, "apiKeys");
    }

    @Override
    public Optional<AuthenticatedProject> authenticate(String rawApiKey) {
        return apiKeys.authenticate(rawApiKey)
                .map(authentication ->
                        new AuthenticatedProject(authentication.projectId().toString()));
    }
}
