package io.springagentops.evaluation.internal;

import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.springagentops.evaluation.ComparisonEngine;
import io.springagentops.evaluation.EvaluationAuditPort;
import io.springagentops.evaluation.EvaluationException;
import io.springagentops.evaluation.EvaluationManagement;
import io.springagentops.evaluation.EvaluatorDefinition;
import io.springagentops.evaluation.QualityGateEngine;
import io.springagentops.evaluation.QualityGateEventPort;
import io.springagentops.evaluation.QualityGateManagement;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcQualityGateManagement implements QualityGateManagement {
    private static final TypeReference<List<QualityGateEngine.Rule>> RULES = new TypeReference<>() { };
    private static final TypeReference<List<QualityGateEngine.RuleResult>> RULE_RESULTS =
            new TypeReference<>() { };
    private static final TypeReference<List<EvaluationManagement.EvaluatorResult>> EVALUATOR_RESULTS =
            new TypeReference<>() { };
    private static final TypeReference<List<EvaluatorDefinition>> DEFINITIONS = new TypeReference<>() { };

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final Clock clock;
    private final EvaluationAuditPort audit;
    private final QualityGateEngine engine;
    private final QualityGateEventPort events;

    public JdbcQualityGateManagement(JdbcTemplate jdbc, TransactionTemplate transactions,
                                     ObjectMapper json, Clock clock, EvaluationAuditPort audit,
                                     QualityGateEngine engine, QualityGateEventPort events) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.clock = clock;
        this.audit = audit;
        this.engine = engine;
        this.events = events;
    }

    @Override
    public Gate create(String projectId, String actorId, CreateGate command) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        ValidGate valid = validate(command == null ? null : command.name(),
                command == null ? null : command.rules(),
                command != null && command.enabled());
        try {
            return transactions.execute(status -> {
                UUID gateId = UUID.randomUUID();
                UUID versionId = UUID.randomUUID();
                Instant now = clock.instant();
                jdbc.update("INSERT INTO quality_gate (internal_id,project_id,gate_name,active_version,"
                                + "latest_version,created_at,updated_at) VALUES (?,?,?,1,1,?,?)",
                        bytes(gateId), project, valid.name(), timestamp(now), timestamp(now));
                insertVersion(versionId, gateId, project, 1, valid, now);
                audit.record(project, actor, "QUALITY_GATE_CREATED", "QUALITY_GATE", gateId.toString(),
                        summary("version", 1), now);
                GateVersion version = new GateVersion(versionId, gateId, project, valid.name(), 1,
                        valid.enabled(), valid.rules(), now);
                return new Gate(gateId, project, valid.name(), 1, 1, version, now, now);
            });
        } catch (DuplicateKeyException conflict) {
            throw new EvaluationException(409, "GATE_NAME_CONFLICT",
                    "quality gate name already exists in this project");
        }
    }

    @Override
    public Gate update(String projectId, String actorId, UUID gateId, UpdateGate command) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        if (command == null || command.expectedVersion() < 1) throw invalid("expectedVersion is required");
        ValidGate valid = validate(command.name(), command.rules(), command.enabled());
        try {
            return transactions.execute(status -> {
                GateRow before = requireGate(project, gateId, true);
                if (before.latestVersion() != command.expectedVersion()) throw versionConflict();
                long version = Math.addExact(before.latestVersion(), 1);
                UUID versionId = UUID.randomUUID();
                Instant now = clock.instant();
                insertVersion(versionId, before.id(), project, version, valid, now);
                jdbc.update("UPDATE quality_gate SET gate_name=?,active_version=?,latest_version=?,updated_at=? "
                                + "WHERE internal_id=? AND latest_version=?",
                        valid.name(), version, version, timestamp(now), bytes(before.id()),
                        command.expectedVersion());
                audit.record(project, actor, "QUALITY_GATE_VERSION_CREATED", "QUALITY_GATE",
                        before.id().toString(), summary("version", version), now);
                GateVersion active = new GateVersion(versionId, before.id(), project, valid.name(), version,
                        valid.enabled(), valid.rules(), now);
                return new Gate(before.id(), project, valid.name(), version, version, active,
                        before.createdAt(), now);
            });
        } catch (DuplicateKeyException conflict) {
            throw new EvaluationException(409, "GATE_NAME_CONFLICT",
                    "quality gate name already exists in this project");
        }
    }

    @Override
    public Gate activate(String projectId, String actorId, UUID gateId, long version) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        if (version < 1) throw invalid("version must be positive");
        return transactions.execute(status -> {
            GateRow gate = requireGate(project, gateId, true);
            GateVersion active = getVersion(project, gate.id(), version)
                    .orElseThrow(() -> new EvaluationException(404, "GATE_VERSION_NOT_FOUND",
                            "quality gate version was not found"));
            Instant now = clock.instant();
            jdbc.update("UPDATE quality_gate SET active_version=?,gate_name=?,updated_at=? WHERE internal_id=?",
                    version, active.name(), timestamp(now), bytes(gate.id()));
            audit.record(project, actor, "QUALITY_GATE_VERSION_ACTIVATED", "QUALITY_GATE",
                    gate.id().toString(), summary("version", version), now);
            return new Gate(gate.id(), project, active.name(), version, gate.latestVersion(), active,
                    gate.createdAt(), now);
        });
    }

    @Override
    public Optional<Gate> get(String projectId, UUID gateId) {
        if (gateId == null) return Optional.empty();
        String project = required(projectId, "projectId", 128);
        return jdbc.query(gateSelect() + " WHERE project_id=? AND internal_id=?", this::mapGate,
                        project, bytes(gateId)).stream().findFirst()
                .map(row -> row.view(getVersion(project, row.id(), row.activeVersion()).orElseThrow()));
    }

    @Override
    public Optional<GateVersion> getVersion(String projectId, UUID gateId, long version) {
        if (gateId == null || version < 1) return Optional.empty();
        return jdbc.query(versionSelect() + " WHERE project_id=? AND gate_id=? AND version_number=?",
                this::mapVersion, required(projectId, "projectId", 128), bytes(gateId), version)
                .stream().findFirst();
    }

    @Override
    public GateEvaluation evaluate(String projectId, String actorId, UUID gateId, UUID comparisonId) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        if (gateId == null || comparisonId == null) throw invalid("gateId and comparisonId are required");
        GateRow gate = requireGate(project, gateId, false);
        GateVersion version = getVersion(project, gate.id(), gate.activeVersion()).orElseThrow();
        return evaluate(project, actor, gate, version, comparisonId);
    }

    @Override
    public GateEvaluation evaluate(String projectId, String actorId, UUID gateId,
                                   long gateVersion, UUID comparisonId) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        if (gateId == null || comparisonId == null || gateVersion < 1) {
            throw invalid("gateId, gateVersion and comparisonId are required");
        }
        GateRow gate = requireGate(project, gateId, false);
        GateVersion version = getVersion(project, gate.id(), gateVersion)
                .orElseThrow(() -> new EvaluationException(404, "GATE_VERSION_NOT_FOUND",
                        "quality gate version was not found"));
        return evaluate(project, actor, gate, version, comparisonId);
    }

    private GateEvaluation evaluate(String project, String actor, GateRow gate,
                                    GateVersion version, UUID comparisonId) {
        ComparisonRow comparison = requireComparison(project, comparisonId);
        Optional<GateEvaluation> replay = findEvaluation(version.id(), comparison.id());
        if (replay.isPresent()) return replay.orElseThrow();
        try {
            return transactions.execute(status -> createEvaluation(
                    project, actor, gate, version, comparison));
        } catch (DuplicateKeyException race) {
            return findEvaluation(version.id(), comparison.id()).orElseThrow(() -> race);
        }
    }

    @Override
    public Optional<GateEvaluation> getEvaluation(String projectId, UUID evaluationId) {
        if (evaluationId == null) return Optional.empty();
        return jdbc.query(evaluationSelect() + " WHERE project_id=? AND internal_id=?",
                this::mapEvaluation, required(projectId, "projectId", 128), bytes(evaluationId))
                .stream().findFirst();
    }

    @Override
    public List<Gate> list(String projectId, int limit) {
        String project = required(projectId, "projectId", 128); int bounded = bounded(limit);
        return jdbc.query(gateSelect() + " WHERE project_id=? ORDER BY updated_at DESC,internal_id DESC LIMIT ?",
                this::mapGate, project, bounded).stream()
                .map(row -> row.view(getVersion(project, row.id(), row.activeVersion()).orElseThrow())).toList();
    }

    @Override
    public List<GateVersion> listVersions(String projectId, UUID gateId, int limit) {
        String project = required(projectId, "projectId", 128); requireGate(project, gateId, false);
        return jdbc.query(versionSelect() + " WHERE project_id=? AND gate_id=? ORDER BY version_number DESC LIMIT ?",
                this::mapVersion, project, bytes(gateId), bounded(limit));
    }

    @Override
    public List<GateEvaluation> listEvaluations(String projectId, UUID gateId, int limit) {
        String project = required(projectId, "projectId", 128); requireGate(project, gateId, false);
        return jdbc.query(evaluationSelect() + " WHERE project_id=? AND gate_id=? ORDER BY evaluated_at DESC,internal_id DESC LIMIT ?",
                this::mapEvaluation, project, bytes(gateId), bounded(limit));
    }

    private GateEvaluation createEvaluation(String project, String actor, GateRow gate,
                                            GateVersion version, ComparisonRow comparison) {
        QualityGateEngine.Input input = new QualityGateEngine.Input(
                comparison.digest(), comparison.result(), candidateCases(comparison.candidateRunId()));
        QualityGateEngine.Evaluation evaluated = engine.evaluate(
                new QualityGateEngine.GateVersion(version.id(), version.enabled(), version.rules()), input);
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.update("INSERT INTO quality_gate_evaluation (internal_id,project_id,gate_id,gate_version_id,"
                        + "gate_version,comparison_id,comparison_digest,status_name,rule_results_json,"
                        + "result_digest,evaluated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                bytes(id), project, bytes(gate.id()), bytes(version.id()), version.version(),
                bytes(comparison.id()), comparison.digest(), evaluated.status().name(),
                write(evaluated.ruleResults()), evaluated.resultDigest(), timestamp(now));
        audit.record(project, actor, "QUALITY_GATE_EVALUATED", "QUALITY_GATE_EVALUATION", id.toString(),
                "{\"gateId\":\"" + gate.id() + "\",\"gateVersion\":" + version.version()
                        + ",\"status\":\"" + evaluated.status() + "\"}", now);
        List<String> failed = evaluated.ruleResults().stream()
                .filter(item -> item.status() == QualityGateEngine.Status.FAILED)
                .map(QualityGateEngine.RuleResult::ruleId).toList();
        events.publish(new QualityGateEventPort.Summary("quality-gate.evaluated.v1", id, project,
                gate.id(), version.id(), comparison.id(), evaluated.status(), failed,
                evaluated.resultDigest(), now));
        return new GateEvaluation(id, project, gate.id(), version.id(), version.version(),
                comparison.id(), comparison.digest(), evaluated.status(), evaluated.ruleResults(),
                now, evaluated.resultDigest());
    }

    private List<QualityGateEngine.CaseOutcome> candidateCases(UUID runId) {
        List<EvaluatorDefinition> definitions = jdbc.queryForObject(
                "SELECT evaluator_definitions_json FROM evaluation_run WHERE internal_id=?",
                (result, row) -> read(result.getString(1), DEFINITIONS), bytes(runId));
        Map<String, EvaluatorDefinition> definitionsById = new HashMap<>();
        if (definitions != null) definitions.forEach(item -> definitionsById.put(item.id(), item));
        return jdbc.query("SELECT case_id,status_name,evaluator_results_json "
                        + "FROM evaluation_case_execution WHERE run_id=? ORDER BY case_id",
                (result, row) -> new QualityGateEngine.CaseOutcome(result.getString("case_id"),
                        result.getString("status_name"),
                        outcomes(read(result.getString("evaluator_results_json"), EVALUATOR_RESULTS),
                                definitionsById)),
                bytes(runId));
    }

    private List<QualityGateEngine.EvaluatorOutcome> outcomes(
            List<EvaluationManagement.EvaluatorResult> results,
            Map<String, EvaluatorDefinition> definitions) {
        List<QualityGateEngine.EvaluatorOutcome> outcomes = new ArrayList<>();
        for (EvaluationManagement.EvaluatorResult result : results) {
            String definitionId = result.definitionId() == null ? result.evaluatorRef() : result.definitionId();
            EvaluatorDefinition definition = definitions.get(definitionId);
            String type = result.evaluatorType() != null ? result.evaluatorType()
                    : definition == null ? null : definition.type();
            outcomes.add(new QualityGateEngine.EvaluatorOutcome(result.evaluatorRef(), type,
                    definition == null ? Set.of() : tags(definition.config()), result.outcome()));
        }
        return List.copyOf(outcomes);
    }

    private static Set<String> tags(JsonNode config) {
        Set<String> tags = new HashSet<>();
        JsonNode values = config.path("tags");
        if (values.isArray()) values.forEach(value -> {
            if (value.isTextual() && !value.textValue().isBlank()) tags.add(value.textValue());
        });
        return Set.copyOf(tags);
    }

    private ComparisonRow requireComparison(String project, UUID comparisonId) {
        ComparisonRow comparison = jdbc.query("SELECT internal_id,project_id,candidate_run_id,"
                        + "result_json,result_digest FROM evaluation_comparison WHERE internal_id=?",
                this::mapComparison, bytes(comparisonId)).stream().findFirst()
                .orElseThrow(() -> new EvaluationException(404, "RESOURCE_NOT_FOUND",
                        "comparison was not found"));
        if (!project.equals(comparison.projectId())) throw scopeMismatch();
        return comparison;
    }

    private GateRow requireGate(String project, UUID gateId, boolean lock) {
        if (gateId == null) throw invalid("gateId is required");
        GateRow gate = jdbc.query(gateSelect() + " WHERE internal_id=?" + (lock ? " FOR UPDATE" : ""),
                this::mapGate, bytes(gateId)).stream().findFirst()
                .orElseThrow(() -> new EvaluationException(404, "RESOURCE_NOT_FOUND",
                        "quality gate was not found"));
        if (!project.equals(gate.projectId())) throw scopeMismatch();
        return gate;
    }

    private Optional<GateEvaluation> findEvaluation(UUID versionId, UUID comparisonId) {
        return jdbc.query(evaluationSelect() + " WHERE gate_version_id=? AND comparison_id=?",
                this::mapEvaluation, bytes(versionId), bytes(comparisonId)).stream().findFirst();
    }

    private void insertVersion(UUID id, UUID gateId, String project, long version,
                               ValidGate valid, Instant now) {
        jdbc.update("INSERT INTO quality_gate_version (internal_id,gate_id,project_id,version_number,"
                        + "gate_name,enabled,rules_json,created_at) VALUES (?,?,?,?,?,?,?,?)",
                bytes(id), bytes(gateId), project, version, valid.name(), valid.enabled(),
                write(valid.rules()), timestamp(now));
    }

    private ValidGate validate(String name, List<QualityGateEngine.Rule> rules, boolean enabled) {
        String validName = required(name, "name", 256);
        if (rules == null || rules.isEmpty()) throw invalid("at least one rule is required");
        List<QualityGateEngine.Rule> copy = List.copyOf(rules);
        new QualityGateEngine.GateVersion(UUID.randomUUID(), enabled, copy);
        return new ValidGate(validName, enabled, copy);
    }

    private GateRow mapGate(ResultSet result, int row) throws SQLException {
        return new GateRow(uuid(result, "internal_id"), result.getString("project_id"),
                result.getString("gate_name"), result.getLong("active_version"),
                result.getLong("latest_version"), result.getTimestamp("created_at").toInstant(),
                result.getTimestamp("updated_at").toInstant());
    }

    private GateVersion mapVersion(ResultSet result, int row) throws SQLException {
        return new GateVersion(uuid(result, "internal_id"), uuid(result, "gate_id"),
                result.getString("project_id"), result.getString("gate_name"),
                result.getLong("version_number"), result.getBoolean("enabled"),
                read(result.getString("rules_json"), RULES),
                result.getTimestamp("created_at").toInstant());
    }

    private GateEvaluation mapEvaluation(ResultSet result, int row) throws SQLException {
        return new GateEvaluation(uuid(result, "internal_id"), result.getString("project_id"),
                uuid(result, "gate_id"), uuid(result, "gate_version_id"),
                result.getLong("gate_version"), uuid(result, "comparison_id"),
                result.getString("comparison_digest"),
                QualityGateEngine.Status.valueOf(result.getString("status_name")),
                read(result.getString("rule_results_json"), RULE_RESULTS),
                result.getTimestamp("evaluated_at").toInstant(),
                result.getString("result_digest"));
    }

    private ComparisonRow mapComparison(ResultSet result, int row) throws SQLException {
        return new ComparisonRow(uuid(result, "internal_id"), result.getString("project_id"),
                uuid(result, "candidate_run_id"),
                read(result.getString("result_json"), ComparisonEngine.Result.class),
                result.getString("result_digest"));
    }

    private String gateSelect() {
        return "SELECT internal_id,project_id,gate_name,active_version,latest_version,created_at,updated_at "
                + "FROM quality_gate";
    }

    private String versionSelect() {
        return "SELECT internal_id,gate_id,project_id,version_number,gate_name,enabled,rules_json,created_at "
                + "FROM quality_gate_version";
    }

    private String evaluationSelect() {
        return "SELECT internal_id,project_id,gate_id,gate_version_id,gate_version,comparison_id,"
                + "comparison_digest,status_name,rule_results_json,result_digest,evaluated_at "
                + "FROM quality_gate_evaluation";
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("quality gate value is not serializable", exception);
        }
    }

    private <T> T read(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored quality gate value is invalid", exception);
        }
    }

    private <T> T read(String value, TypeReference<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored quality gate value is invalid", exception);
        }
    }

    private static String required(String value, String field, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum) {
            throw invalid(field + " is required and must be at most " + maximum + " characters");
        }
        return value;
    }

    private static EvaluationException invalid(String message) {
        return new EvaluationException(400, "INVALID_REQUEST", message);
    }
    private static int bounded(int limit) {
        if (limit < 1 || limit > 100) throw invalid("limit must be between 1 and 100");
        return limit;
    }

    private static EvaluationException versionConflict() {
        return new EvaluationException(409, "GATE_VERSION_CONFLICT", "quality gate version changed");
    }

    private static EvaluationException scopeMismatch() {
        return new EvaluationException(404, "PROJECT_SCOPE_MISMATCH",
                "quality gate, comparison and project scope do not match");
    }

    private static String summary(String field, long value) {
        return "{\"" + field + "\":" + value + "}";
    }

    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }

    private static UUID uuid(ResultSet result, String column) throws SQLException {
        ByteBuffer value = ByteBuffer.wrap(result.getBytes(column));
        return new UUID(value.getLong(), value.getLong());
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }

    private record ValidGate(String name, boolean enabled, List<QualityGateEngine.Rule> rules) { }
    private record ComparisonRow(UUID id, String projectId, UUID candidateRunId,
                                 ComparisonEngine.Result result, String digest) { }
    private record GateRow(UUID id, String projectId, String name, long activeVersion,
                           long latestVersion, Instant createdAt, Instant updatedAt) {
        Gate view(GateVersion version) {
            return new Gate(id, projectId, name, activeVersion, latestVersion, version,
                    createdAt, updatedAt);
        }
    }
}
