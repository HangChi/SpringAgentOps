package io.springagentops.evaluation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QualityGateManagement {
    Gate create(String projectId, String actorId, CreateGate command);
    Gate update(String projectId, String actorId, UUID gateId, UpdateGate command);
    Gate activate(String projectId, String actorId, UUID gateId, long version);
    Optional<Gate> get(String projectId, UUID gateId);
    Optional<GateVersion> getVersion(String projectId, UUID gateId, long version);
    GateEvaluation evaluate(String projectId, String actorId, UUID gateId, UUID comparisonId);
    GateEvaluation evaluate(String projectId, String actorId, UUID gateId,
                            long gateVersion, UUID comparisonId);
    Optional<GateEvaluation> getEvaluation(String projectId, UUID evaluationId);
    List<Gate> list(String projectId, int limit);
    List<GateVersion> listVersions(String projectId, UUID gateId, int limit);
    List<GateEvaluation> listEvaluations(String projectId, UUID gateId, int limit);

    record CreateGate(String name, boolean enabled, List<QualityGateEngine.Rule> rules) { }
    record UpdateGate(String name, boolean enabled, List<QualityGateEngine.Rule> rules,
                      long expectedVersion) { }
    record Gate(UUID id, String projectId, String name, long activeVersion, long latestVersion,
                GateVersion version, Instant createdAt, Instant updatedAt) { }
    record GateVersion(UUID id, UUID gateId, String projectId, String name, long version,
                       boolean enabled, List<QualityGateEngine.Rule> rules, Instant createdAt) {
        public GateVersion {
            rules = List.copyOf(rules);
        }
    }
    record GateEvaluation(UUID id, String projectId, UUID gateId, UUID gateVersionId,
                          long gateVersion, UUID comparisonId, String comparisonDigest,
                          QualityGateEngine.Status status,
                          List<QualityGateEngine.RuleResult> ruleResults,
                          Instant evaluatedAt, String resultDigest) {
        public GateEvaluation {
            ruleResults = List.copyOf(ruleResults);
        }
    }
}
