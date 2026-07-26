package io.springagentops.evaluation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@FunctionalInterface
public interface QualityGateEventPort {
    void publish(Summary summary);

    record Summary(String eventType, UUID evaluationId, String projectId, UUID gateId,
                   UUID gateVersionId, UUID comparisonId, QualityGateEngine.Status status,
                   List<String> failedRuleIds, String resultDigest, Instant occurredAt) {
        public Summary {
            failedRuleIds = List.copyOf(failedRuleIds);
        }
    }
}
