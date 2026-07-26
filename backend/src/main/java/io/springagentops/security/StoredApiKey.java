package io.springagentops.security;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Persistable API key metadata. It intentionally cannot hold the raw credential. */
public record StoredApiKey(
        UUID id,
        UUID projectId,
        String label,
        String prefix,
        String salt,
        String hash,
        String pepperReference,
        Instant createdAt,
        Instant expiresAt,
        Instant revokeAfter,
        Instant revokedAt,
        Instant lastUsedAt,
        long version) {

    public StoredApiKey {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(projectId, "projectId");
        requireText(label, "label");
        requireText(prefix, "prefix");
        requireText(salt, "salt");
        requireText(hash, "hash");
        requireText(pepperReference, "pepperReference");
        Objects.requireNonNull(createdAt, "createdAt");
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
    }

    public boolean activeAt(Instant now) {
        return revokedAt == null
                && (expiresAt == null || now.isBefore(expiresAt))
                && (revokeAfter == null || now.isBefore(revokeAfter));
    }

    public StoredApiKey scheduleRevocation(Instant at) {
        return copy(at, revokedAt, lastUsedAt);
    }

    public StoredApiKey revoke(Instant at) {
        return copy(revokeAfter, at, lastUsedAt);
    }

    public StoredApiKey usedAt(Instant at) {
        return copy(revokeAfter, revokedAt, at);
    }

    private StoredApiKey copy(
            Instant newRevokeAfter, Instant newRevokedAt, Instant newLastUsedAt) {
        return new StoredApiKey(
                id, projectId, label, prefix, salt, hash, pepperReference, createdAt,
                expiresAt, newRevokeAfter, newRevokedAt, newLastUsedAt, version + 1);
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
