package io.springagentops.evaluation.internal;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.springagentops.evaluation.BaselineComparisonManagement;
import io.springagentops.evaluation.ComparisonEngine;
import io.springagentops.evaluation.EvaluationAuditPort;
import io.springagentops.evaluation.EvaluationException;
import io.springagentops.evaluation.EvaluationManagement;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcBaselineComparisonManagement implements BaselineComparisonManagement {
    private static final TypeReference<List<EvaluationManagement.EvaluatorResult>> EVALUATOR_RESULTS =
            new TypeReference<>() { };
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final Clock clock;
    private final EvaluationAuditPort audit;
    private final ComparisonEngine engine;

    public JdbcBaselineComparisonManagement(JdbcTemplate jdbc, TransactionTemplate transactions,
                                            ObjectMapper json, Clock clock, EvaluationAuditPort audit,
                                            ComparisonEngine engine) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.clock = clock;
        this.audit = audit;
        this.engine = engine;
    }

    @Override
    public Baseline setBaseline(String projectId, String actorId, UUID suiteId, String channel,
                                UUID runId, long expectedVersion) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        String validChannel = channel(channel);
        if (suiteId == null || runId == null) throw invalid("suiteId and runId are required");
        if (expectedVersion < 0) throw invalid("expectedVersion must not be negative");
        return transactions.execute(status -> {
            requireCompletedRun(project, suiteId, runId);
            Optional<Baseline> current = jdbc.query(
                    "SELECT project_id,suite_id,channel_name,run_id,version_number,updated_at "
                            + "FROM evaluation_baseline WHERE project_id=? AND suite_id=? AND channel_name=? FOR UPDATE",
                    this::mapBaseline, project, bytes(suiteId), validChannel).stream().findFirst();
            Instant now = clock.instant();
            if (current.isEmpty()) {
                if (expectedVersion != 0) throw conflict();
                jdbc.update("INSERT INTO evaluation_baseline "
                                + "(project_id,suite_id,channel_name,run_id,version_number,updated_at) VALUES (?,?,?,?,1,?)",
                        project, bytes(suiteId), validChannel, bytes(runId), timestamp(now));
                audit.record(project, actor, "EVALUATION_BASELINE_SET", "BASELINE", suiteId.toString(),
                        summary(validChannel, runId, 1), now);
                return new Baseline(project, suiteId, validChannel, runId, 1, now);
            }
            Baseline before = current.orElseThrow();
            if (before.version() != expectedVersion) throw conflict();
            long version = Math.addExact(before.version(), 1);
            jdbc.update("UPDATE evaluation_baseline SET run_id=?,version_number=?,updated_at=? "
                            + "WHERE project_id=? AND suite_id=? AND channel_name=? AND version_number=?",
                    bytes(runId), version, timestamp(now), project, bytes(suiteId), validChannel, expectedVersion);
            audit.record(project, actor, "EVALUATION_BASELINE_REPLACED", "BASELINE", suiteId.toString(),
                    summary(validChannel, runId, version), now);
            return new Baseline(project, suiteId, validChannel, runId, version, now);
        });
    }

    @Override
    public Optional<Baseline> getBaseline(String projectId, UUID suiteId, String channel) {
        return jdbc.query("SELECT project_id,suite_id,channel_name,run_id,version_number,updated_at "
                        + "FROM evaluation_baseline WHERE project_id=? AND suite_id=? AND channel_name=?",
                this::mapBaseline, required(projectId, "projectId", 128), bytesRequired(suiteId), channel(channel))
                .stream().findFirst();
    }

    @Override
    public Comparison compare(String projectId, String actorId, String idempotencyKey,
                              CreateComparison command) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        String key = required(idempotencyKey, "Idempotency-Key", 128);
        if (command == null || command.suiteId() == null || command.candidateRunId() == null) {
            throw invalid("suiteId and candidateRunId are required");
        }
        String validChannel = channel(command.channel());
        CreateComparison valid = new CreateComparison(command.suiteId(), validChannel, command.candidateRunId());
        Optional<Comparison> replay = findByKey(project, key);
        if (replay.isPresent()) return replay(valid, replay.orElseThrow());
        try {
            return transactions.execute(status -> createComparison(project, actor, key, valid));
        } catch (DuplicateKeyException race) {
            return replay(valid, findByKey(project, key).orElseThrow(() -> race));
        }
    }

    @Override
    public Optional<Comparison> getComparison(String projectId, UUID comparisonId) {
        return jdbc.query(comparisonSelect() + " WHERE project_id=? AND internal_id=?", this::mapComparison,
                required(projectId, "projectId", 128), bytesRequired(comparisonId)).stream().findFirst();
    }

    @Override
    public ComparisonPage listComparisons(String projectId, int limit, String cursor) {
        String project = required(projectId, "projectId", 128);
        if (limit < 1 || limit > 100) throw invalid("limit must be between 1 and 100");
        PageCursor page = decodeCursor(cursor);
        String sql = comparisonSelect() + " WHERE project_id=?";
        List<Object> args = new ArrayList<>();
        args.add(project);
        if (page != null) {
            sql += " AND (created_at<? OR (created_at=? AND internal_id<?))";
            args.add(timestamp(page.createdAt())); args.add(timestamp(page.createdAt())); args.add(bytes(page.id()));
        }
        sql += " ORDER BY created_at DESC,internal_id DESC LIMIT ?";
        args.add(limit + 1);
        List<Comparison> rows = jdbc.query(sql, this::mapComparison, args.toArray());
        String next = null;
        if (rows.size() > limit) {
            Comparison last = rows.get(limit - 1);
            next = encodeCursor(last.createdAt(), last.id());
            rows = rows.subList(0, limit);
        }
        List<ComparisonSummary> items = rows.stream().map(value -> new ComparisonSummary(value.id(),
                value.projectId(), value.suiteId(), value.channel(), value.baselineRunId(),
                value.candidateRunId(), classification(value.result()), value.createdAt())).toList();
        return new ComparisonPage(items, next);
    }

    private Comparison createComparison(String project, String actor, String key, CreateComparison command) {
        Baseline baseline = getBaseline(project, command.suiteId(), command.channel())
                .orElseThrow(() -> new EvaluationException(404, "BASELINE_NOT_FOUND", "baseline was not found"));
        RunRow baselineRun = requireCompletedRun(project, command.suiteId(), baseline.runId());
        RunRow candidateRun = requireCompletedRun(project, command.suiteId(), command.candidateRunId());
        if (!baselineRun.datasetVersionId().equals(candidateRun.datasetVersionId())) {
            throw new EvaluationException(422, "DATASET_VERSION_MISMATCH",
                    "baseline and candidate must use the same dataset version");
        }
        ComparisonEngine.Result result = engine.compare(projection(baselineRun), projection(candidateRun));
        String encoded = write(result);
        String digest = digest(encoded);
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.update("INSERT INTO evaluation_comparison (internal_id,project_id,suite_id,channel_name,"
                        + "baseline_run_id,candidate_run_id,dataset_version_id,algorithm_version,result_json,"
                        + "result_digest,idempotency_key,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                bytes(id), project, bytes(command.suiteId()), command.channel(), bytes(baseline.runId()),
                bytes(command.candidateRunId()), bytes(baselineRun.datasetVersionId()),
                ComparisonEngine.ALGORITHM_VERSION, encoded, digest, key, timestamp(now));
        audit.record(project, actor, "EVALUATION_COMPARISON_CREATED", "COMPARISON", id.toString(),
                "{\"baselineRunId\":\"" + baseline.runId() + "\",\"candidateRunId\":\""
                        + command.candidateRunId() + "\"}", now);
        return new Comparison(id, project, command.suiteId(), command.channel(), baseline.runId(),
                command.candidateRunId(), baselineRun.datasetVersionId(), ComparisonEngine.ALGORITHM_VERSION,
                result, digest, now);
    }

    private Comparison replay(CreateComparison command, Comparison existing) {
        if (!existing.suiteId().equals(command.suiteId()) || !existing.channel().equals(command.channel())
                || !existing.candidateRunId().equals(command.candidateRunId())) {
            throw new EvaluationException(409, "IDEMPOTENCY_CONFLICT",
                    "idempotency key was already used for another comparison");
        }
        return existing;
    }

    private RunRow requireCompletedRun(String project, UUID suiteId, UUID runId) {
        RunRow row = jdbc.query("SELECT internal_id,project_id,suite_id,dataset_version_id,status_name "
                        + "FROM evaluation_run WHERE internal_id=?", this::mapRun, bytes(runId)).stream().findFirst()
                .orElseThrow(() -> new EvaluationException(404, "RESOURCE_NOT_FOUND", "evaluation run was not found"));
        if (!row.projectId().equals(project) || !row.suiteId().equals(suiteId)) {
            throw new EvaluationException(404, "PROJECT_SCOPE_MISMATCH",
                    "run, suite and project scope do not match");
        }
        if (!"COMPLETED".equals(row.status())) {
            throw new EvaluationException(422, "RUN_NOT_COMPLETED", "baseline and candidate runs must be completed");
        }
        return row;
    }

    private ComparisonEngine.RunProjection projection(RunRow run) {
        List<ComparisonEngine.CaseProjection> cases = jdbc.query(
                "SELECT case_id,status_name,duration_ms,cost_micros,cost_currency,tool_error_count,"
                        + "evaluator_results_json FROM evaluation_case_execution WHERE run_id=? ORDER BY case_id",
                (result, row) -> new ComparisonEngine.CaseProjection(result.getString("case_id"),
                        result.getString("status_name"), nullableLong(result, "duration_ms"),
                        nullableLong(result, "cost_micros"), result.getString("cost_currency"),
                        nullableLong(result, "tool_error_count"), scores(result.getString("evaluator_results_json"))),
                bytes(run.id()));
        return new ComparisonEngine.RunProjection(run.id(), run.datasetVersionId(), cases);
    }

    private List<Double> scores(String encoded) {
        List<Double> scores = new ArrayList<>();
        for (EvaluationManagement.EvaluatorResult result : read(encoded, EVALUATOR_RESULTS)) {
            if (result.score() != null) scores.add(result.score());
        }
        return List.copyOf(scores);
    }

    private Optional<Comparison> findByKey(String project, String key) {
        return jdbc.query(comparisonSelect() + " WHERE project_id=? AND idempotency_key=?", this::mapComparison,
                project, key).stream().findFirst();
    }

    private String comparisonSelect() {
        return "SELECT internal_id,project_id,suite_id,channel_name,baseline_run_id,candidate_run_id,"
                + "dataset_version_id,algorithm_version,result_json,result_digest,created_at FROM evaluation_comparison";
    }

    private Baseline mapBaseline(ResultSet result, int row) throws SQLException {
        return new Baseline(result.getString("project_id"), uuid(result, "suite_id"),
                result.getString("channel_name"), uuid(result, "run_id"), result.getLong("version_number"),
                result.getTimestamp("updated_at").toInstant());
    }

    private Comparison mapComparison(ResultSet result, int row) throws SQLException {
        return new Comparison(uuid(result, "internal_id"), result.getString("project_id"),
                uuid(result, "suite_id"), result.getString("channel_name"), uuid(result, "baseline_run_id"),
                uuid(result, "candidate_run_id"), uuid(result, "dataset_version_id"),
                result.getString("algorithm_version"), read(result.getString("result_json"), ComparisonEngine.Result.class),
                result.getString("result_digest"), result.getTimestamp("created_at").toInstant());
    }

    private RunRow mapRun(ResultSet result, int row) throws SQLException {
        return new RunRow(uuid(result, "internal_id"), result.getString("project_id"),
                uuid(result, "suite_id"), uuid(result, "dataset_version_id"), result.getString("status_name"));
    }

    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("comparison is not serializable", exception); }
    }
    private <T> T read(String value, Class<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("stored comparison is invalid", exception); }
    }
    private <T> T read(String value, TypeReference<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("stored evaluation results are invalid", exception); }
    }
    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("cannot digest comparison", exception);
        }
    }
    private static String channel(String value) {
        String channel = value == null || value.isBlank() ? "main" : value;
        if (channel.length() > 63 || !channel.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
            throw new EvaluationException(400, "INVALID_CHANNEL", "channel must be a lowercase slug");
        }
        return channel;
    }
    private static String required(String value, String field, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum) throw invalid(field + " is required");
        return value;
    }
    private static EvaluationException invalid(String message) {
        return new EvaluationException(400, "INVALID_REQUEST", message);
    }
    private static EvaluationException conflict() {
        return new EvaluationException(409, "BASELINE_VERSION_CONFLICT", "baseline version changed");
    }
    private static String summary(String channel, UUID runId, long version) {
        return "{\"channel\":\"" + channel + "\",\"runId\":\"" + runId
                + "\",\"version\":" + version + "}";
    }
    private static byte[] bytesRequired(UUID value) {
        if (value == null) throw invalid("id is required");
        return bytes(value);
    }
    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits()).putLong(value.getLeastSignificantBits()).array();
    }
    private static UUID uuid(ResultSet result, String column) throws SQLException {
        ByteBuffer value = ByteBuffer.wrap(result.getBytes(column));
        return new UUID(value.getLong(), value.getLong());
    }
    private static Timestamp timestamp(Instant value) { return Timestamp.from(value); }
    private static Long nullableLong(ResultSet result, String column) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }
    private static String classification(ComparisonEngine.Result result) {
        if (!result.caseChanges().newFailures().isEmpty()) return "REGRESSED";
        if (!result.caseChanges().fixed().isEmpty()) return "IMPROVED";
        if (!result.caseChanges().incomparable().isEmpty()) return "NOT_COMPARABLE";
        return "UNCHANGED";
    }
    private static String encodeCursor(Instant createdAt, UUID id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (createdAt.toString() + "|" + id).getBytes(StandardCharsets.UTF_8));
    }
    private static PageCursor decodeCursor(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.length() > 4096) throw invalid("cursor is invalid");
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8).split("\\|", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            return new PageCursor(Instant.parse(parts[0]), UUID.fromString(parts[1]));
        } catch (RuntimeException invalid) { throw new EvaluationException(400, "INVALID_CURSOR", "cursor is invalid"); }
    }
    private record PageCursor(Instant createdAt, UUID id) { }
    private record RunRow(UUID id, String projectId, UUID suiteId, UUID datasetVersionId, String status) { }
}
