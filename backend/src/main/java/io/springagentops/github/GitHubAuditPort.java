package io.springagentops.github;

import java.time.Instant;

@FunctionalInterface
public interface GitHubAuditPort {
    void record(String projectId, String actorId, String action, String resourceType,
                String resourceId, String summaryJson, Instant occurredAt);
}
