package io.springagentops.evaluation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

public interface EvaluationManagement {
    Suite createSuite(String projectId, String actorId, CreateSuite command);
    Suite updateSuite(String projectId, String actorId, UUID suiteId, UpdateSuite command);
    List<Suite> listSuites(String projectId);
    Optional<Suite> getSuite(String projectId, UUID suiteId);
    Run createRun(String projectId, String actorId, String idempotencyKey, UUID suiteId);
    Optional<Run> getRun(String projectId, UUID runId);
    List<Run> listRuns(String projectId);
    List<CaseResult> listCases(String projectId, UUID runId);
    Run cancel(String projectId, String actorId, UUID runId);

    enum RunStatus { PENDING, RUNNING, COMPLETED, FAILED, CANCELLED }
    enum CaseStatus { PENDING, RUNNING, PASSED, FAILED, ERROR, CANCELLED }

    record Limits(int concurrency, int timeoutSeconds, int maxAttempts, int maxResponseBytes,
                  long maxRunTokens, long maxRunCostMicros, int failureBudget) { }
    record CreateSuite(String name, UUID datasetVersionId, String endpoint, String secretRef,
                       List<String> evaluatorRefs, Limits limits, List<EvaluatorDefinition> evaluators) {
        public CreateSuite(String name, UUID datasetVersionId, String endpoint, String secretRef,
                           List<String> evaluatorRefs, Limits limits) {
            this(name, datasetVersionId, endpoint, secretRef, evaluatorRefs, limits, List.of());
        }
    }
    record UpdateSuite(String name, UUID datasetVersionId, String endpoint, String secretRef,
                       List<String> evaluatorRefs, Limits limits, List<EvaluatorDefinition> evaluators) {
        public UpdateSuite(String name, UUID datasetVersionId, String endpoint, String secretRef,
                           List<String> evaluatorRefs, Limits limits) {
            this(name, datasetVersionId, endpoint, secretRef, evaluatorRefs, limits, List.of());
        }
    }
    record Suite(UUID id, String projectId, String name, int revision, UUID datasetVersionId,
                 String endpoint, boolean hasSecret, List<String> evaluatorRefs, Limits limits,
                 Instant createdAt, Instant updatedAt, List<EvaluatorDefinition> evaluators) {
        public Suite(UUID id, String projectId, String name, int revision, UUID datasetVersionId,
                     String endpoint, boolean hasSecret, List<String> evaluatorRefs, Limits limits,
                     Instant createdAt, Instant updatedAt) {
            this(id, projectId, name, revision, datasetVersionId, endpoint, hasSecret, evaluatorRefs,
                    limits, createdAt, updatedAt, List.of());
        }
    }
    record Snapshot(int suiteRevision, UUID datasetVersionId, String endpoint,
                    List<String> evaluatorRefs, Limits limits, List<EvaluatorDefinition> evaluators) {
        public Snapshot(int suiteRevision, UUID datasetVersionId, String endpoint,
                        List<String> evaluatorRefs, Limits limits) {
            this(suiteRevision, datasetVersionId, endpoint, evaluatorRefs, limits, List.of());
        }
    }
    record Progress(int total, int pending, int running, int passed, int failed,
                    int error, int cancelled) { }
    record Run(UUID id, String projectId, UUID suiteId, Snapshot snapshot, RunStatus status,
               boolean cancellationRequested, Progress progress, String failureCode,
               Instant createdAt, Instant startedAt, Instant completedAt) { }
    record EvaluatorResult(String evaluatorRef, String outcome, Double score, String reason,
                           String definitionId, String reasonCode, JsonNode details,
                           String evaluatorType, String evaluatorVersion, String configDigest) {
        public EvaluatorResult(String evaluatorRef, String outcome, Double score, String reason) {
            this(evaluatorRef, outcome, score, reason, null, null, null, null, null, null);
        }
    }
    record CaseResult(String caseId, CaseStatus status, int attempts, String outputReference,
                      String traceId, Long durationMs, Long tokens, Long costMicros,
                      String costCurrency, Long toolErrorCount, String errorCode,
                      List<EvaluatorResult> evaluatorResults) {
        public CaseResult(String caseId, CaseStatus status, int attempts, String outputReference,
                          String traceId, Long durationMs, Long tokens, Long costMicros,
                          String errorCode, List<EvaluatorResult> evaluatorResults) {
            this(caseId, status, attempts, outputReference, traceId, durationMs, tokens, costMicros,
                    null, null, errorCode, evaluatorResults);
        }
    }
}
