package io.springagentops.dataset;

import java.time.Instant;
import java.util.UUID;

/** Append-only audit boundary. Summaries must never contain Test Case payloads. */
@FunctionalInterface
public interface DatasetAuditPort {
    void append(Event event);

    record Event(
            UUID id,
            String projectId,
            String actorId,
            String action,
            String resourceType,
            String resourceId,
            String beforeSummary,
            String afterSummary,
            Instant occurredAt) { }
}
