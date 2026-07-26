package io.springagentops.security;

/** Append-only boundary. There is intentionally no update or delete operation. */
@FunctionalInterface
public interface AuditPort {
    void append(AuditEvent event);
}
