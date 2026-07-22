package io.springagentops.evaluation;

import java.time.Instant;

@FunctionalInterface
public interface EvaluationAuditPort {
    void record(String projectId, String actorId, String action, String resourceType,
                String resourceId, String summaryJson, Instant occurredAt);
}
