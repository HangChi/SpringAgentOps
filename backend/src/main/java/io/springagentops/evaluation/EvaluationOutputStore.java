package io.springagentops.evaluation;

import java.util.UUID;

@FunctionalInterface
public interface EvaluationOutputStore {
    String store(String projectId, UUID runId, String caseId, String attemptKey,
                 String mediaType, byte[] payload);
}
