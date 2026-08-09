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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.dataset.DatasetSnapshotPort;
import io.springagentops.evaluation.EvaluationAuditPort;
import io.springagentops.evaluation.EvaluationEndpointPolicy;
import io.springagentops.evaluation.EvaluationException;
import io.springagentops.evaluation.EvaluationManagement;
import io.springagentops.evaluation.EvaluationProperties;
import io.springagentops.evaluation.BuiltInEvaluators;
import io.springagentops.evaluation.EvaluatorDefinition;
import io.springagentops.evaluation.EvaluatorRegistry;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcEvaluationManagement implements EvaluationManagement {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() { };
    private static final TypeReference<List<EvaluatorDefinition>> DEFINITIONS = new TypeReference<>() { };
    private static final TypeReference<List<EvaluatorResult>> EVALUATOR_RESULTS = new TypeReference<>() { };
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final Clock clock;
    private final DatasetSnapshotPort snapshots;
    private final EvaluationProperties properties;
    private final EvaluationEndpointPolicy endpoints;
    private final EvaluationAuditPort audit;
    private final EvaluatorRegistry evaluators;

    public JdbcEvaluationManagement(JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json,
                                    Clock clock, DatasetSnapshotPort snapshots, EvaluationProperties properties,
                                    EvaluationEndpointPolicy endpoints, EvaluationAuditPort audit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.clock = clock;
        this.snapshots = snapshots;
        this.properties = properties;
        this.endpoints = endpoints;
        this.audit = audit;
        this.evaluators = BuiltInEvaluators.registry(json);
    }

    @Override
    public Suite createSuite(String projectId, String actorId, CreateSuite command) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        ValidSuite valid = validate(command.name(), command.datasetVersionId(), command.endpoint(),
                command.secretRef(), command.evaluatorRefs(), command.limits(), command.evaluators());
        snapshots.loadPublished(project, valid.datasetVersionId());
        return transactions.execute(status -> {
            UUID id = UUID.randomUUID();
            Instant now = clock.instant();
            insertSuite(id, project, valid, 1, now);
            audit.record(project, actor, "EVALUATION_SUITE_CREATED", "SUITE", id.toString(),
                    summary("revision", 1), now);
            return suite(id, project, valid, 1, now, now);
        });
    }

    @Override
    public Suite updateSuite(String projectId, String actorId, UUID suiteId, UpdateSuite command) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        return transactions.execute(status -> {
            SuiteRow before = requireSuiteRow(project, suiteId, true);
            String secret = command.secretRef() == null ? before.secretRef() : command.secretRef();
            ValidSuite valid = validate(command.name(), command.datasetVersionId(), command.endpoint(),
                    secret, command.evaluatorRefs(), command.limits(), command.evaluators());
            snapshots.loadPublished(project, valid.datasetVersionId());
            int revision = before.revision() + 1;
            Instant now = clock.instant();
            jdbc.update("UPDATE evaluation_suite SET suite_name=?, revision_number=?, dataset_version_id=?, "
                            + "endpoint_uri=?, endpoint_secret_ref=?, evaluator_refs_json=?, evaluator_definitions_json=?, concurrency_limit=?, "
                            + "timeout_seconds=?, max_attempts=?, max_response_bytes=?, max_run_tokens=?, "
                            + "max_run_cost_micros=?, failure_budget=?, updated_at=? WHERE project_id=? AND internal_id=?",
                    valid.name(), revision, bytes(valid.datasetVersionId()), valid.endpoint(), valid.secretRef(),
                    write(valid.evaluatorRefs()), write(valid.evaluators()), valid.limits().concurrency(), valid.limits().timeoutSeconds(),
                    valid.limits().maxAttempts(), valid.limits().maxResponseBytes(),
                    valid.limits().maxRunTokens(), valid.limits().maxRunCostMicros(),
                    valid.limits().failureBudget(), timestamp(now), project, bytes(suiteId));
            audit.record(project, actor, "EVALUATION_SUITE_UPDATED", "SUITE", suiteId.toString(),
                    summary("revision", revision), now);
            return suite(suiteId, project, valid, revision, before.createdAt(), now);
        });
    }

    @Override
    public SuitePage listSuites(String projectId, SuiteFilters filters) {
        String project = required(projectId, "projectId", 128);
        SuiteFilters bounded = filters == null ? new SuiteFilters(null, 100, null) : filters;
        PageCursor cursor = decodeCursor(bounded.cursor(), "suite", project + "\n" + bounded.query());
        StringBuilder sql = new StringBuilder(suiteSelect() + " WHERE project_id=?");
        List<Object> parameters = new ArrayList<>(); parameters.add(project);
        if (bounded.query() != null) {
            sql.append(" AND (LOCATE(LOWER(?),LOWER(suite_name))>0 OR LOCATE(LOWER(?),LOWER(endpoint_uri))>0)");
            parameters.add(bounded.query()); parameters.add(bounded.query());
        }
        page(sql, parameters, "updated_at", cursor);
        sql.append(" ORDER BY updated_at DESC,internal_id DESC LIMIT ?"); parameters.add(bounded.limit() + 1);
        List<Suite> rows = jdbc.query(sql.toString(), this::mapSuite, parameters.toArray());
        boolean more = rows.size() > bounded.limit();
        List<Suite> items = more ? List.copyOf(rows.subList(0, bounded.limit())) : List.copyOf(rows);
        return new SuitePage(items, more ? encodeCursor("suite", project + "\n" + bounded.query(),
                items.getLast().updatedAt(), items.getLast().id()) : null);
    }

    @Override
    public Optional<Suite> getSuite(String projectId, UUID suiteId) {
        return jdbc.query(suiteSelect() + " WHERE project_id=? AND internal_id=?", this::mapSuite,
                required(projectId, "projectId", 128), bytes(suiteId)).stream().findFirst();
    }

    @Override
    public Run createRun(String projectId, String actorId, String idempotencyKey, UUID suiteId) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        String key = required(idempotencyKey, "Idempotency-Key", 128);
        if (suiteId == null) throw invalid("suiteId is required");
        Optional<Run> existing = findByKey(project, key);
        if (existing.isPresent()) {
            if (!existing.orElseThrow().suiteId().equals(suiteId)) {
                throw new EvaluationException(409, "IDEMPOTENCY_CONFLICT",
                        "idempotency key was already used with another suite");
            }
            return existing.orElseThrow();
        }
        SuiteRow suite = requireSuiteRow(project, suiteId, false);
        DatasetSnapshotPort.Snapshot dataset = snapshots.loadPublished(project, suite.datasetVersionId());
        List<DatasetSnapshotPort.TestCase> cases = dataset.cases().stream()
                .filter(DatasetSnapshotPort.TestCase::enabled).toList();
        if (cases.size() > properties.maxCases()) {
            throw new EvaluationException(422, "LIMIT_EXCEEDED", "dataset exceeds the configured case limit");
        }
        try {
            return transactions.execute(status -> insertRun(project, actor, key, suite, cases));
        } catch (DuplicateKeyException race) {
            Run replay = findByKey(project, key).orElseThrow(() -> race);
            if (!replay.suiteId().equals(suiteId)) {
                throw new EvaluationException(409, "IDEMPOTENCY_CONFLICT",
                        "idempotency key was already used with another suite");
            }
            return replay;
        }
    }

    @Override
    public Optional<Run> getRun(String projectId, UUID runId) {
        return jdbc.query(runSelect() + " WHERE project_id=? AND internal_id=?", this::mapRun,
                required(projectId, "projectId", 128), bytes(runId)).stream().findFirst();
    }

    @Override
    public RunPage listRuns(String projectId, RunFilters filters) {
        String project = required(projectId, "projectId", 128);
        RunFilters bounded = filters == null ? new RunFilters(null, null, 100, null) : filters;
        String binding = project + "\n" + bounded.suiteId() + "\n" + bounded.status();
        PageCursor cursor = decodeCursor(bounded.cursor(), "run", binding);
        StringBuilder sql = new StringBuilder(runSelect() + " WHERE project_id=?");
        List<Object> parameters = new ArrayList<>(); parameters.add(project);
        if (bounded.suiteId() != null) { sql.append(" AND suite_id=?"); parameters.add(bytes(bounded.suiteId())); }
        if (bounded.status() != null) { sql.append(" AND status_name=?"); parameters.add(bounded.status().name()); }
        page(sql, parameters, "created_at", cursor);
        sql.append(" ORDER BY created_at DESC,internal_id DESC LIMIT ?"); parameters.add(bounded.limit() + 1);
        List<Run> rows = jdbc.query(sql.toString(), this::mapRun, parameters.toArray());
        boolean more = rows.size() > bounded.limit();
        List<Run> items = more ? List.copyOf(rows.subList(0, bounded.limit())) : List.copyOf(rows);
        return new RunPage(items, more ? encodeCursor("run", binding,
                items.getLast().createdAt(), items.getLast().id()) : null);
    }

    @Override
    public List<CaseResult> listCases(String projectId, UUID runId) {
        if (getRun(projectId, runId).isEmpty()) {
            throw notFound("evaluation run was not found");
        }
        return jdbc.query("SELECT case_id,status_name,attempt_count,output_reference,trace_id,duration_ms,"
                        + "token_count,cost_micros,cost_currency,tool_error_count,error_code,evaluator_results_json "
                        + "FROM evaluation_case_execution WHERE project_id=? AND run_id=? "
                        + "ORDER BY ordinal_number,case_id", this::mapCase,
                projectId, bytes(runId));
    }

    @Override
    public Run cancel(String projectId, String actorId, UUID runId) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        return transactions.execute(status -> {
            Run current = jdbc.query(runSelect() + " WHERE project_id=? AND internal_id=? FOR UPDATE",
                    this::mapRun, project, bytes(runId)).stream().findFirst()
                    .orElseThrow(() -> notFound("evaluation run was not found"));
            if (terminal(current.status())) {
                return current;
            }
            Instant now = clock.instant();
            jdbc.update("UPDATE evaluation_run SET cancellation_requested=TRUE WHERE internal_id=?", bytes(runId));
            jdbc.update("UPDATE evaluation_case_execution c JOIN evaluation_job j "
                            + "ON j.run_id=c.run_id AND j.case_id=c.case_id "
                            + "SET c.status_name='CANCELLED',c.completed_at=?,c.lease_until=NULL "
                            + "WHERE c.run_id=? AND j.status_name='PENDING' "
                            + "AND c.status_name IN ('PENDING','RUNNING')",
                    timestamp(now), bytes(runId));
            jdbc.update("UPDATE evaluation_job SET status_name='DONE', lease_until=NULL, updated_at=? "
                            + "WHERE run_id=? AND status_name='PENDING'", timestamp(now), bytes(runId));
            refreshRun(runId, now, false);
            audit.record(project, actor, "EVALUATION_RUN_CANCEL_REQUESTED", "RUN", runId.toString(),
                    summary("cancellationRequested", true), now);
            return getRun(project, runId).orElseThrow();
        });
    }

    private Run insertRun(String project, String actor, String key, SuiteRow suite,
                          List<DatasetSnapshotPort.TestCase> cases) {
        UUID runId = UUID.randomUUID();
        Instant now = clock.instant();
        String initial = cases.isEmpty() ? "COMPLETED" : "PENDING";
        Instant completed = cases.isEmpty() ? now : null;
        Limits limits = suite.limits();
        jdbc.update("INSERT INTO evaluation_run (internal_id,project_id,suite_id,suite_revision,dataset_version_id,"
                        + "endpoint_uri,endpoint_secret_ref,evaluator_refs_json,evaluator_definitions_json,concurrency_limit,timeout_seconds,"
                        + "max_attempts,max_response_bytes,max_run_tokens,max_run_cost_micros,failure_budget,"
                        + "status_name,cancellation_requested,total_count,pending_count,running_count,passed_count,"
                        + "failed_count,error_count,cancelled_count,consumed_tokens,consumed_cost_micros,failure_code,"
                        + "idempotency_key,created_at,started_at,completed_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,FALSE,?,?,0,0,0,0,0,0,0,NULL,?,?,NULL,?)",
                bytes(runId), project, bytes(suite.id()), suite.revision(), bytes(suite.datasetVersionId()),
                suite.endpoint(), suite.secretRef(), write(suite.evaluatorRefs()), write(suite.evaluators()), limits.concurrency(),
                limits.timeoutSeconds(), limits.maxAttempts(), limits.maxResponseBytes(), limits.maxRunTokens(),
                limits.maxRunCostMicros(), limits.failureBudget(), initial, cases.size(), cases.size(), key,
                timestamp(now), timestamp(completed));
        int ordinal = 0;
        for (DatasetSnapshotPort.TestCase item : cases) {
            UUID caseInternalId = UUID.randomUUID();
            jdbc.update("INSERT INTO evaluation_case_execution (internal_id,run_id,project_id,case_id,ordinal_number,"
                            + "input_json,expected_output_json,expected_output_present,status_name,attempt_count,"
                            + "attempt_key,lease_until,output_reference,trace_id,duration_ms,token_count,cost_micros,"
                            + "error_code,evaluator_results_json,started_at,completed_at) "
                            + "VALUES (?,?,?,?,?,?,?,?, 'PENDING',0,NULL,NULL,NULL,NULL,NULL,NULL,NULL,NULL,'[]',NULL,NULL)",
                    bytes(caseInternalId), bytes(runId), project, item.id(), ordinal++, write(item.input()),
                    item.expectedOutput() == null ? null : write(item.expectedOutput()), item.expectedOutputPresent());
            jdbc.update("INSERT INTO evaluation_job (internal_id,run_id,case_id,status_name,attempt_count,lease_until,"
                            + "next_attempt_at,last_error_code,created_at,updated_at) "
                            + "VALUES (?,?,?,'PENDING',0,NULL,?,NULL,?,?)",
                    bytes(UUID.randomUUID()), bytes(runId), item.id(), timestamp(now), timestamp(now), timestamp(now));
        }
        audit.record(project, actor, "EVALUATION_RUN_CREATED", "RUN", runId.toString(),
                "{\"caseCount\":" + cases.size() + ",\"suiteRevision\":" + suite.revision() + "}", now);
        return getRun(project, runId).orElseThrow();
    }

    private void insertSuite(UUID id, String project, ValidSuite valid, int revision, Instant now) {
        Limits limits = valid.limits();
        jdbc.update("INSERT INTO evaluation_suite (internal_id,project_id,suite_name,revision_number,dataset_version_id,"
                        + "endpoint_uri,endpoint_secret_ref,evaluator_refs_json,evaluator_definitions_json,concurrency_limit,timeout_seconds,"
                        + "max_attempts,max_response_bytes,max_run_tokens,max_run_cost_micros,failure_budget,created_at,updated_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                bytes(id), project, valid.name(), revision, bytes(valid.datasetVersionId()), valid.endpoint(),
                valid.secretRef(), write(valid.evaluatorRefs()), write(valid.evaluators()), limits.concurrency(), limits.timeoutSeconds(),
                limits.maxAttempts(), limits.maxResponseBytes(), limits.maxRunTokens(), limits.maxRunCostMicros(),
                limits.failureBudget(), timestamp(now), timestamp(now));
    }

    private ValidSuite validate(String name, UUID versionId, String endpoint, String secretRef,
                                List<String> evaluatorRefs, Limits limits, List<EvaluatorDefinition> definitions) {
        String validName = required(name, "name", 256);
        if (versionId == null) throw invalid("datasetVersionId is required");
        String validEndpoint = endpoints.validate(endpoint).uri().toString();
        List<String> refs = evaluatorRefs == null ? List.of() : evaluatorRefs.stream()
                .map(ref -> required(ref, "evaluatorRef", 256)).distinct().toList();
        if (refs.size() > 32) throw new EvaluationException(422, "LIMIT_EXCEEDED", "too many evaluators");
        List<EvaluatorDefinition> validDefinitions = definitions == null ? List.of() : List.copyOf(definitions);
        if (validDefinitions.size() > 32) throw new EvaluationException(422, "LIMIT_EXCEEDED", "too many evaluators");
        evaluators.validateDefinitions(validDefinitions);
        if (secretRef != null && secretRef.length() > 512) throw invalid("secretRef is too long");
        Limits effectiveLimits = limits == null ? defaultLimits() : limits;
        validateLimits(effectiveLimits);
        return new ValidSuite(validName, versionId, validEndpoint,
                secretRef == null || secretRef.isBlank() ? null : secretRef, refs, effectiveLimits, validDefinitions);
    }

    private Limits defaultLimits() {
        return new Limits(Math.min(4, properties.maxConcurrency()),
                Math.min(60, properties.maxTimeoutSeconds()), 1, properties.maxResponseBytes(),
                properties.maxRunTokens(), properties.maxRunCostMicros(), properties.maxCases());
    }

    private void validateLimits(Limits limits) {
        if (limits == null || limits.concurrency() < 1 || limits.timeoutSeconds() < 1
                || limits.maxAttempts() < 1 || limits.maxResponseBytes() < 1
                || limits.maxRunTokens() < 0 || limits.maxRunCostMicros() < 0 || limits.failureBudget() < 0) {
            throw invalid("evaluation limits must be positive");
        }
        if (limits.concurrency() > properties.maxConcurrency()
                || limits.timeoutSeconds() > properties.maxTimeoutSeconds()
                || limits.maxAttempts() > properties.maxAttempts()
                || limits.maxResponseBytes() > properties.maxResponseBytes()
                || limits.maxRunTokens() > properties.maxRunTokens()
                || limits.maxRunCostMicros() > properties.maxRunCostMicros()) {
            throw new EvaluationException(422, "LIMIT_EXCEEDED", "suite limits exceed a platform hard limit");
        }
    }

    private Optional<Run> findByKey(String project, String key) {
        return jdbc.query(runSelect() + " WHERE project_id=? AND idempotency_key=?", this::mapRun,
                project, key).stream().findFirst();
    }

    private SuiteRow requireSuiteRow(String project, UUID suiteId, boolean lock) {
        return jdbc.query(suiteSelect() + " WHERE project_id=? AND internal_id=?" + (lock ? " FOR UPDATE" : ""),
                this::mapSuiteRow, project, bytes(suiteId)).stream().findFirst()
                .orElseThrow(() -> notFound("evaluation suite was not found"));
    }

    private Suite mapSuite(ResultSet result, int row) throws SQLException { return mapSuiteRow(result, row).view(); }

    private SuiteRow mapSuiteRow(ResultSet result, int row) throws SQLException {
        UUID id = uuid(result, "internal_id");
        String project = result.getString("project_id");
        ValidSuite valid = new ValidSuite(result.getString("suite_name"), uuid(result, "dataset_version_id"),
                result.getString("endpoint_uri"), result.getString("endpoint_secret_ref"),
                read(result.getString("evaluator_refs_json"), STRINGS), limits(result),
                read(result.getString("evaluator_definitions_json"), DEFINITIONS));
        return new SuiteRow(id, project, valid, result.getInt("revision_number"),
                result.getTimestamp("created_at").toInstant(), result.getTimestamp("updated_at").toInstant());
    }

    private Run mapRun(ResultSet result, int row) throws SQLException {
        Limits limits = limits(result);
        Snapshot snapshot = new Snapshot(result.getInt("suite_revision"), uuid(result, "dataset_version_id"),
                result.getString("endpoint_uri"), read(result.getString("evaluator_refs_json"), STRINGS), limits,
                read(result.getString("evaluator_definitions_json"), DEFINITIONS));
        Progress progress = new Progress(result.getInt("total_count"), result.getInt("pending_count"),
                result.getInt("running_count"), result.getInt("passed_count"), result.getInt("failed_count"),
                result.getInt("error_count"), result.getInt("cancelled_count"));
        return new Run(uuid(result, "internal_id"), result.getString("project_id"), uuid(result, "suite_id"),
                snapshot, RunStatus.valueOf(result.getString("status_name")),
                result.getBoolean("cancellation_requested"), progress, result.getString("failure_code"),
                instant(result, "created_at"), instant(result, "started_at"), instant(result, "completed_at"));
    }

    private CaseResult mapCase(ResultSet result, int row) throws SQLException {
        return new CaseResult(result.getString("case_id"), CaseStatus.valueOf(result.getString("status_name")),
                result.getInt("attempt_count"), result.getString("output_reference"), result.getString("trace_id"),
                nullableLong(result, "duration_ms"), nullableLong(result, "token_count"),
                nullableLong(result, "cost_micros"), result.getString("cost_currency"),
                nullableLong(result, "tool_error_count"), result.getString("error_code"),
                read(result.getString("evaluator_results_json"), EVALUATOR_RESULTS));
    }

    private Limits limits(ResultSet result) throws SQLException {
        return new Limits(result.getInt("concurrency_limit"), result.getInt("timeout_seconds"),
                result.getInt("max_attempts"), result.getInt("max_response_bytes"),
                result.getLong("max_run_tokens"), result.getLong("max_run_cost_micros"),
                result.getInt("failure_budget"));
    }

    private void refreshRun(UUID runId, Instant now, boolean infrastructureFailure) {
        int pending = count(runId, "PENDING");
        int running = count(runId, "RUNNING");
        int passed = count(runId, "PASSED");
        int failed = count(runId, "FAILED");
        int error = count(runId, "ERROR");
        int cancelled = count(runId, "CANCELLED");
        boolean cancellation = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT cancellation_requested FROM evaluation_run WHERE internal_id=?", Boolean.class, bytes(runId)));
        String status = null;
        String failureCode = null;
        Instant completed = null;
        if (infrastructureFailure) {
            status = "FAILED";
            failureCode = "INFRASTRUCTURE_ERROR";
            completed = now;
        } else if (pending == 0 && running == 0) {
            status = cancellation ? "CANCELLED" : "COMPLETED";
            completed = now;
        }
        jdbc.update("UPDATE evaluation_run SET pending_count=?,running_count=?,passed_count=?,failed_count=?,"
                        + "error_count=?,cancelled_count=?,status_name=COALESCE(?,status_name),"
                        + "failure_code=COALESCE(?,failure_code),completed_at=COALESCE(?,completed_at) WHERE internal_id=?",
                pending, running, passed, failed, error, cancelled, status, failureCode,
                timestamp(completed), bytes(runId));
    }

    private int count(UUID runId, String state) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM evaluation_case_execution WHERE run_id=? AND status_name=?",
                Integer.class, bytes(runId), state);
    }

    private String suiteSelect() {
        return "SELECT internal_id,project_id,suite_name,revision_number,dataset_version_id,endpoint_uri,"
                + "endpoint_secret_ref,evaluator_refs_json,evaluator_definitions_json,concurrency_limit,timeout_seconds,max_attempts,"
                + "max_response_bytes,max_run_tokens,max_run_cost_micros,failure_budget,created_at,updated_at "
                + "FROM evaluation_suite";
    }

    private String runSelect() {
        return "SELECT internal_id,project_id,suite_id,suite_revision,dataset_version_id,endpoint_uri,"
                + "evaluator_refs_json,evaluator_definitions_json,concurrency_limit,timeout_seconds,max_attempts,max_response_bytes,"
                + "max_run_tokens,max_run_cost_micros,failure_budget,status_name,cancellation_requested,"
                + "total_count,pending_count,running_count,passed_count,failed_count,error_count,cancelled_count,"
                + "failure_code,created_at,started_at,completed_at FROM evaluation_run";
    }

    private <T> T read(String value, TypeReference<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("stored evaluation JSON is invalid", exception); }
    }

    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException exception) { throw new IllegalArgumentException("value cannot be encoded", exception); }
    }

    private static boolean terminal(RunStatus value) {
        return value == RunStatus.COMPLETED || value == RunStatus.FAILED || value == RunStatus.CANCELLED;
    }

    private static String required(String value, String field, int max) {
        if (value == null || value.isBlank() || value.length() > max) throw invalid(field + " is required and must be at most " + max + " characters");
        return value;
    }
    private static EvaluationException invalid(String message) { return new EvaluationException(400, "INVALID_REQUEST", message); }
    private static EvaluationException notFound(String message) { return new EvaluationException(404, "RESOURCE_NOT_FOUND", message); }
    private static String summary(String key, Object value) { return "{\"" + key + "\":" + (value instanceof String ? "\"" + value + "\"" : value) + "}"; }
    private static void page(StringBuilder sql, List<Object> parameters, String timeColumn,
                             PageCursor cursor) {
        if (cursor == null) return;
        sql.append(" AND (").append(timeColumn).append("<? OR (").append(timeColumn)
                .append("=? AND internal_id<?))");
        parameters.add(timestamp(cursor.time()));
        parameters.add(timestamp(cursor.time()));
        parameters.add(bytes(cursor.id()));
    }
    private static String encodeCursor(String kind, String binding, Instant time, UUID id) {
        ByteBuffer value = ByteBuffer.allocate(36).putLong(fingerprint(kind + "\n" + binding))
                .putLong(time.getEpochSecond()).putInt(time.getNano())
                .putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.array());
    }
    private static PageCursor decodeCursor(String encoded, String kind, String binding) {
        if (encoded == null) return null;
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(encoded);
            if (bytes.length != 36) throw new IllegalArgumentException("invalid cursor length");
            ByteBuffer value = ByteBuffer.wrap(bytes);
            if (value.getLong() != fingerprint(kind + "\n" + binding)) {
                throw new IllegalArgumentException("cursor binding mismatch");
            }
            return new PageCursor(Instant.ofEpochSecond(value.getLong(), value.getInt()),
                    new UUID(value.getLong(), value.getLong()));
        }
        catch (RuntimeException exception) {
            throw new EvaluationException(400, "INVALID_CURSOR", "cursor is invalid for this query");
        }
    }
    private static long fingerprint(String value) {
        try {
            return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8))).getLong();
        }
        catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
    private static byte[] bytes(UUID value) { return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits()).putLong(value.getLeastSignificantBits()).array(); }
    private static UUID uuid(ResultSet result, String column) throws SQLException { ByteBuffer value = ByteBuffer.wrap(result.getBytes(column)); return new UUID(value.getLong(), value.getLong()); }
    private static Timestamp timestamp(Instant value) { return value == null ? null : Timestamp.from(value); }
    private static Instant instant(ResultSet result, String column) throws SQLException { Timestamp value = result.getTimestamp(column); return value == null ? null : value.toInstant(); }
    private static Long nullableLong(ResultSet result, String column) throws SQLException { long value = result.getLong(column); return result.wasNull() ? null : value; }

    private record ValidSuite(String name, UUID datasetVersionId, String endpoint, String secretRef,
                              List<String> evaluatorRefs, Limits limits, List<EvaluatorDefinition> evaluators) { }
    private record PageCursor(Instant time, UUID id) { }
    private record SuiteRow(UUID id, String projectId, ValidSuite valid, int revision,
                            Instant createdAt, Instant updatedAt) {
        String name() { return valid.name(); }
        UUID datasetVersionId() { return valid.datasetVersionId(); }
        String endpoint() { return valid.endpoint(); }
        String secretRef() { return valid.secretRef(); }
        List<String> evaluatorRefs() { return valid.evaluatorRefs(); }
        List<EvaluatorDefinition> evaluators() { return valid.evaluators(); }
        Limits limits() { return valid.limits(); }
        Suite view() { return suite(id, projectId, valid, revision, createdAt, updatedAt); }
    }
    private static Suite suite(UUID id, String project, ValidSuite valid, int revision, Instant created, Instant updated) {
        return new Suite(id, project, valid.name(), revision, valid.datasetVersionId(), valid.endpoint(),
                valid.secretRef() != null, List.copyOf(valid.evaluatorRefs()), valid.limits(), created, updated,
                List.copyOf(valid.evaluators()));
    }
}
