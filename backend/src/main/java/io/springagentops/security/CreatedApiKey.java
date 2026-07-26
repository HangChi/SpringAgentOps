package io.springagentops.security;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** One-time creation/rotation result. Callers must not persist rawValue. */
public record CreatedApiKey(
        UUID id, UUID projectId, String label, String prefix, String rawValue, Instant expiresAt) {

    public CreatedApiKey {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(prefix, "prefix");
        Objects.requireNonNull(rawValue, "rawValue");
    }

    @Override
    public String toString() {
        return "CreatedApiKey[id=" + id
                + ", projectId=" + projectId
                + ", label=" + label
                + ", prefix=" + prefix
                + ", rawValue=[REDACTED]"
                + ", expiresAt=" + expiresAt + "]";
    }
}
