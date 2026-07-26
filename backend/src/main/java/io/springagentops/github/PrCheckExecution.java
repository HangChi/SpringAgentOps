package io.springagentops.github;

import java.time.Instant;
import java.util.UUID;

public record PrCheckExecution(
        UUID id, UUID configurationId, String projectId, String repositoryNodeId,
        String repositoryFullName, long pullRequestNumber, String headSha, UUID suiteId,
        String suiteName, String baselineChannel, long configVersion,
        UUID gateId, long gateVersion, int attempt,
        Status status, Long checkRunId, UUID evaluationRunId, Conclusion conclusion,
        String lastPublishedState, Instant createdAt, Instant updatedAt) {

    public enum Status {
        RECEIVED, FILTERING, QUEUED, RUNNING, COMPLETED, SKIPPED, SUPERSEDED, ERROR
    }

    public enum Conclusion { SUCCESS, FAILURE, NEUTRAL, CANCELLED, TIMED_OUT }

    public PrCheckExecution withCheckRun(long value, Instant now) {
        return copy(Status.QUEUED, value, evaluationRunId, conclusion, "QUEUED", now);
    }

    public PrCheckExecution withEvaluation(UUID value, Instant now) {
        return copy(Status.RUNNING, checkRunId, value, conclusion, "IN_PROGRESS", now);
    }

    public PrCheckExecution completed(Conclusion value, String published, Instant now) {
        return copy(Status.COMPLETED, checkRunId, evaluationRunId, value, published, now);
    }

    public PrCheckExecution superseded(Instant now) {
        return copy(Status.SUPERSEDED, checkRunId, evaluationRunId, Conclusion.CANCELLED,
                "SUPERSEDED", now);
    }

    private PrCheckExecution copy(Status newStatus, Long checkId, UUID evaluationId,
                                  Conclusion newConclusion, String published, Instant now) {
        return new PrCheckExecution(id, configurationId, projectId, repositoryNodeId,
                repositoryFullName, pullRequestNumber, headSha, suiteId, suiteName,
                baselineChannel, configVersion, gateId, gateVersion, attempt, newStatus, checkId,
                evaluationId, newConclusion, published, createdAt, now);
    }
}
