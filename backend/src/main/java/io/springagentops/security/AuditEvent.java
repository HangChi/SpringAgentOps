package io.springagentops.security;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record AuditEvent(
        UUID id,
        String actorId,
        Instant occurredAt,
        UUID projectId,
        String action,
        String target,
        String summary) {

    public AuditEvent {
        Objects.requireNonNull(id, "id");
        requireText(actorId, "actorId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        requireText(action, "action");
        requireText(target, "target");
        requireText(summary, "summary");
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
