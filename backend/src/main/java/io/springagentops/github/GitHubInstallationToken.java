package io.springagentops.github;

import java.time.Instant;

public final class GitHubInstallationToken {
    private final String value;
    private final Instant expiresAt;

    GitHubInstallationToken(String value, Instant expiresAt) {
        this.value = value;
        this.expiresAt = expiresAt;
    }

    public String authorizationValue() {
        return value;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    @Override
    public String toString() {
        return "GitHubInstallationToken[value=[REDACTED], expiresAt=" + expiresAt + "]";
    }
}
