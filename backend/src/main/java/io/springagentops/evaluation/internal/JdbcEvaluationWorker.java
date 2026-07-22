package io.springagentops.evaluation.internal;

import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.evaluation.AgentCallException;
import io.springagentops.evaluation.AgentClient;
import io.springagentops.evaluation.EvaluationAuditPort;
import io.springagentops.evaluation.EvaluationEndpointPolicy;
import io.springagentops.evaluation.EvaluationException;
import io.springagentops.evaluation.EvaluationManagement;
import io.springagentops.evaluation.EvaluationProperties;
import io.springagentops.evaluation.Evaluator;
import io.springagentops.evaluation.BuiltInEvaluators;
import io.springagentops.evaluation.EvaluatorDefinition;
import io.springagentops.evaluation.EvaluatorInput;
import io.springagentops.evaluation.EvaluatorRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcEvaluationWorker {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() { };
    private static final TypeReference<List<EvaluatorDefinition>> DEFINITIONS = new TypeReference<>() { };
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final Clock clock;
    private final EvaluationProperties properties;
    private final EvaluationEndpointPolicy endpoints;
    private final AgentClient agent;
    private final Evaluator evaluator;
    private final EvaluationAuditPort audit;
    private final EvaluatorRegistry builtIns;

    public JdbcEvaluationWorker(JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json,
                                Clock clock, EvaluationProperties properties,
                                EvaluationEndpointPolicy endpoints, AgentClient agent,
                                Evaluator evaluator, EvaluationAuditPort audit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.clock = clock;
        this.properties = properties;
        this.endpoints = endpoints;
        this.agent = agent;
        this.evaluator = evaluator;
        this.audit = audit;
        this.builtIns = BuiltInEvaluators.registry(json);
    }

    /** Claims and executes at most one durable case job. */
    public boolean processNext() {
        Claim claim = transactions.execute(status -> claim());
        if (claim == null) return false;
        if (claim.work() == null) return true;
        Work work = claim.work();
        try {
            EvaluationEndpointPolicy.SafeEndpoint safe = endpoints.validate(work.endpoint());
            AgentClient.Response response = invokeWithHeartbeat(work, safe);
            if (response == null || response.outputReference() == null || response.outputReference().isBlank()) {
                throw new AgentCallException("AGENT_INVALID_RESPONSE", "agent response has no output reference", false);
            }
            if (response.responseBytes() > work.limits().maxResponseBytes()) {
                finishError(work, "RESPONSE_LIMIT_EXCEEDED", response);
                return true;
            }
            List<EvaluationManagement.EvaluatorResult> results = evaluate(work, response);
            boolean evaluatorError = results.stream().anyMatch(result -> "ERROR".equals(result.outcome()));
            String status = evaluatorError ? "ERROR"
                    : results.stream().anyMatch(result -> "FAIL".equals(result.outcome())) ? "FAILED" : "PASSED";
            finish(work, status, evaluatorError ? "EVALUATOR_ERROR" : null, response, results);
        } catch (AgentCallException exception) {
            if (exception.retryable() && work.attempt() < work.limits().maxAttempts()) {
                retry(work, exception.code());
            } else {
                finishError(work, exception.code(), null);
            }
        } catch (EvaluationException exception) {
            finishError(work, exception.code(), null);
        } catch (InterruptedException exception) {
            if (cancellationRequested(work.runId())) {
                Thread.interrupted();
                finish(work, "CANCELLED", null, null, List.of());
            } else {
                Thread.currentThread().interrupt();
                retryOrFailInfrastructure(work);
            }
        } catch (Exception exception) {
            retryOrFailInfrastructure(work);
        }
        return true;
    }

    public boolean heartbeat(UUID runId, String caseId, String attemptKey) {
        Instant lease = clock.instant().plus(properties.leaseDuration());
        return jdbc.update("UPDATE evaluation_case_execution c JOIN evaluation_job j "
                        + "ON j.run_id=c.run_id AND j.case_id=c.case_id "
                        + "JOIN evaluation_run r ON r.internal_id=c.run_id "
                        + "SET c.lease_until=?,j.lease_until=?,j.updated_at=? "
                        + "WHERE c.run_id=? AND c.case_id=? AND c.attempt_key=? "
                        + "AND c.status_name='RUNNING' AND j.status_name='LEASED' "
                        + "AND r.cancellation_requested=FALSE",
                timestamp(lease), timestamp(lease), timestamp(clock.instant()), bytes(runId), caseId, attemptKey) == 1;
    }

    private AgentClient.Response invokeWithHeartbeat(Work work, EvaluationEndpointPolicy.SafeEndpoint safe)
            throws Exception {
        Thread owner = Thread.currentThread();
        long heartbeatMillis = Math.max(100, properties.leaseDuration().toMillis() / 3);
        Thread heartbeat = Thread.ofVirtual().name("evaluation-heartbeat-" + work.runId()).start(() -> {
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    Thread.sleep(heartbeatMillis);
                    if (!heartbeat(work.runId(), work.caseId(), work.attemptKey())) {
                        owner.interrupt();
                        return;
                    }
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            return agent.invoke(new AgentClient.Request(
                    work.projectId(), work.runId(), work.caseId(), work.attemptKey(), safe.uri(), work.secretRef(),
                    work.input(), java.time.Duration.ofSeconds(work.limits().timeoutSeconds()),
                    work.limits().maxResponseBytes()));
        } finally {
            heartbeat.interrupt();
        }
    }

    private boolean cancellationRequested(UUID runId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT cancellation_requested FROM evaluation_run WHERE internal_id=?", Boolean.class, bytes(runId)));
    }

    private Claim claim() {
        Instant now = clock.instant();
        List<UUID> runIds = jdbc.query("SELECT r.internal_id FROM evaluation_run r "
                        + "WHERE r.status_name IN ('PENDING','RUNNING') AND r.cancellation_requested=FALSE "
                        + "AND (SELECT COUNT(*) FROM evaluation_case_execution c "
                        + "     WHERE c.run_id=r.internal_id AND c.status_name='RUNNING' "
                        + "       AND c.lease_until>=?) < r.concurrency_limit "
                        + "AND EXISTS (SELECT 1 FROM evaluation_job j WHERE j.run_id=r.internal_id "
                        + "     AND ((j.status_name='PENDING' AND j.next_attempt_at<=?) "
                        + "       OR (j.status_name='LEASED' AND j.lease_until<?))) "
                        + "ORDER BY r.created_at,r.internal_id LIMIT 1 FOR UPDATE",
                (result, row) -> uuid(result, "internal_id"), timestamp(now), timestamp(now), timestamp(now));
        if (runIds.isEmpty()) return null;
        UUID runId = runIds.getFirst();
        Job job = jdbc.query("SELECT j.internal_id,j.case_id,j.attempt_count FROM evaluation_job j "
                        + "JOIN evaluation_case_execution c ON c.run_id=j.run_id AND c.case_id=j.case_id "
                        + "WHERE j.run_id=? AND ((j.status_name='PENDING' AND j.next_attempt_at<=?) "
                        + "OR (j.status_name='LEASED' AND j.lease_until<?)) "
                        + "ORDER BY c.ordinal_number,c.case_id LIMIT 1 FOR UPDATE SKIP LOCKED",
                (result, row) -> new Job(uuid(result, "internal_id"), result.getString("case_id"),
                        result.getInt("attempt_count")), bytes(runId), timestamp(now), timestamp(now))
                .stream().findFirst().orElse(null);
        if (job == null) return null;
        Work base = jdbc.query("SELECT r.project_id,r.endpoint_uri,r.endpoint_secret_ref,r.evaluator_refs_json,r.evaluator_definitions_json,"
                        + "r.timeout_seconds,r.max_attempts,r.max_response_bytes,r.max_run_tokens,r.max_run_cost_micros,"
                        + "r.failure_budget,c.input_json,c.expected_output_json,c.expected_output_present,c.attempt_count "
                        + "FROM evaluation_run r JOIN evaluation_case_execution c ON c.run_id=r.internal_id "
                        + "WHERE r.internal_id=? AND c.case_id=? FOR UPDATE",
                (result, row) -> work(result, runId, job.caseId()), bytes(runId), job.caseId()).getFirst();
        int attempt = Math.max(job.attempts(), base.storedAttempt()) + 1;
        if (attempt > base.limits().maxAttempts()) {
            jdbc.update("UPDATE evaluation_job SET status_name='DEAD',lease_until=NULL,last_error_code='ATTEMPTS_EXHAUSTED',updated_at=? WHERE internal_id=?",
                    timestamp(now), bytes(job.id()));
            jdbc.update("UPDATE evaluation_case_execution SET status_name='ERROR',error_code='ATTEMPTS_EXHAUSTED',"
                            + "lease_until=NULL,completed_at=? WHERE run_id=? AND case_id=?",
                    timestamp(now), bytes(runId), job.caseId());
            refresh(runId, now, false);
            return new Claim(null);
        }
        String attemptKey = UUID.randomUUID().toString();
        Instant lease = now.plus(properties.leaseDuration());
        jdbc.update("UPDATE evaluation_job SET status_name='LEASED',attempt_count=?,lease_until=?,updated_at=? WHERE internal_id=?",
                attempt, timestamp(lease), timestamp(now), bytes(job.id()));
        jdbc.update("UPDATE evaluation_case_execution SET status_name='RUNNING',attempt_count=?,attempt_key=?,"
                        + "lease_until=?,started_at=COALESCE(started_at,?),completed_at=NULL WHERE run_id=? AND case_id=?",
                attempt, attemptKey, timestamp(lease), timestamp(now), bytes(runId), job.caseId());
        jdbc.update("UPDATE evaluation_run SET status_name='RUNNING',started_at=COALESCE(started_at,?),"
                        + "pending_count=(SELECT COUNT(*) FROM evaluation_case_execution c WHERE c.run_id=? AND c.status_name='PENDING'),"
                        + "running_count=(SELECT COUNT(*) FROM evaluation_case_execution c WHERE c.run_id=? AND c.status_name='RUNNING') "
                        + "WHERE internal_id=?",
                timestamp(now), bytes(runId), bytes(runId), bytes(runId));
        return new Claim(base.withAttempt(attempt, attemptKey));
    }

    private Work work(ResultSet result, UUID runId, String caseId) throws SQLException {
        EvaluationManagement.Limits limits = new EvaluationManagement.Limits(0,
                result.getInt("timeout_seconds"), result.getInt("max_attempts"),
                result.getInt("max_response_bytes"), result.getLong("max_run_tokens"),
                result.getLong("max_run_cost_micros"), result.getInt("failure_budget"));
        return new Work(runId, result.getString("project_id"), caseId, 0, null,
                result.getString("endpoint_uri"), result.getString("endpoint_secret_ref"),
                readNode(result.getString("input_json")), nullableNode(result.getString("expected_output_json")),
                result.getBoolean("expected_output_present"), readStrings(result.getString("evaluator_refs_json")),
                readDefinitions(result.getString("evaluator_definitions_json")), limits, result.getInt("attempt_count"));
    }

    private List<EvaluationManagement.EvaluatorResult> evaluate(Work work, AgentClient.Response response) throws Exception {
        List<EvaluationManagement.EvaluatorResult> results = new ArrayList<>();
        for (String reference : work.evaluatorRefs()) {
            Evaluator.Result result = evaluator.evaluate(reference,
                    new Evaluator.Context(work.caseId(), work.expected(), response.evaluatorInput()));
            if (result == null || !("PASS".equals(result.outcome()) || "FAIL".equals(result.outcome()))) {
                throw new AgentCallException("EVALUATOR_ERROR", "evaluator returned an invalid outcome", false);
            }
            results.add(new EvaluationManagement.EvaluatorResult(result.evaluatorRef(), result.outcome(),
                    result.score(), result.reason()));
        }
        EvaluatorInput input = new EvaluatorInput(work.caseId(), work.expected(), response.evaluatorInput(),
                response.toolCalls(), new EvaluatorInput.Measurements(response.durationMs(), response.inputTokens(),
                response.outputTokens(), response.tokens(), response.costMicros(), response.currency()));
        for (io.springagentops.evaluation.EvaluatorResult result : builtIns.evaluate(work.evaluatorDefinitions(), input)) {
            results.add(new EvaluationManagement.EvaluatorResult(result.definitionId(), result.status().name(),
                    result.score(), result.reasonCode(), result.definitionId(), result.reasonCode(), result.details(),
                    result.evaluatorType(), result.evaluatorVersion(), result.configDigest()));
        }
        return List.copyOf(results);
    }

    private void finishError(Work work, String code, AgentClient.Response response) {
        finish(work, "ERROR", code, response, List.of());
    }

    private void finish(Work work, String outcome, String errorCode, AgentClient.Response response,
                        List<EvaluationManagement.EvaluatorResult> evaluatorResults) {
        transactions.executeWithoutResult(status -> {
            Instant now = clock.instant();
            RunBudget budget = jdbc.query("SELECT cancellation_requested,consumed_tokens,consumed_cost_micros "
                            + "FROM evaluation_run WHERE internal_id=? FOR UPDATE",
                    (result, row) -> new RunBudget(result.getBoolean("cancellation_requested"),
                            result.getLong("consumed_tokens"), result.getLong("consumed_cost_micros")),
                    bytes(work.runId())).getFirst();
            if (!attemptStillActive(work)) return;
            String finalOutcome = outcome;
            String finalError = errorCode;
            if (budget.cancelled()) {
                finalOutcome = "CANCELLED";
                finalError = null;
            } else if (response != null && (budget.tokens() + zero(response.tokens()) > work.limits().maxRunTokens()
                    || budget.cost() + zero(response.costMicros()) > work.limits().maxRunCostMicros())) {
                finalOutcome = "ERROR";
                finalError = "BUDGET_EXCEEDED";
            }
            jdbc.update("UPDATE evaluation_case_execution SET status_name=?,lease_until=NULL,output_reference=?,"
                            + "trace_id=?,duration_ms=?,token_count=?,cost_micros=?,cost_currency=?,tool_error_count=?,"
                            + "error_code=?,evaluator_results_json=?,"
                            + "completed_at=? WHERE run_id=? AND case_id=? AND attempt_key=? AND status_name='RUNNING'",
                    finalOutcome, response == null ? null : response.outputReference(),
                    response == null ? null : response.traceId(), response == null ? null : response.durationMs(),
                    response == null ? null : response.tokens(), response == null ? null : response.costMicros(),
                    response == null ? null : response.currency(), response == null ? null : response.toolErrorCount(),
                    finalError, write(evaluatorResults), timestamp(now), bytes(work.runId()), work.caseId(), work.attemptKey());
            jdbc.update("UPDATE evaluation_job SET status_name='DONE',lease_until=NULL,last_error_code=?,updated_at=? "
                            + "WHERE run_id=? AND case_id=? AND status_name='LEASED'",
                    finalError, timestamp(now), bytes(work.runId()), work.caseId());
            if (response != null) {
                jdbc.update("UPDATE evaluation_run SET consumed_tokens=consumed_tokens+?,"
                                + "consumed_cost_micros=consumed_cost_micros+? WHERE internal_id=?",
                        zero(response.tokens()), zero(response.costMicros()), bytes(work.runId()));
            }
            enforceFailureBudget(work, now);
            refresh(work.runId(), now, false);
            audit.record(work.projectId(), "evaluation-worker", "EVALUATION_CASE_COMPLETED", "CASE",
                    work.runId() + ":" + work.caseId(), "{\"status\":\"" + finalOutcome
                            + "\",\"attempt\":" + work.attempt() + "}", now);
        });
    }

    private void retry(Work work, String code) {
        transactions.executeWithoutResult(status -> {
            if (!attemptStillActive(work)) return;
            Instant now = clock.instant();
            long seconds = Math.min(60, 1L << Math.min(6, work.attempt() - 1));
            jdbc.update("UPDATE evaluation_case_execution SET attempt_key=NULL,lease_until=NULL "
                            + "WHERE run_id=? AND case_id=? AND attempt_key=? AND status_name='RUNNING'",
                    bytes(work.runId()), work.caseId(), work.attemptKey());
            jdbc.update("UPDATE evaluation_job SET status_name='PENDING',lease_until=NULL,next_attempt_at=?,"
                            + "last_error_code=?,updated_at=? WHERE run_id=? AND case_id=? AND status_name='LEASED'",
                    timestamp(now.plusSeconds(seconds)), code, timestamp(now), bytes(work.runId()), work.caseId());
            refresh(work.runId(), now, false);
        });
    }

    private void retryOrFailInfrastructure(Work work) {
        if (work.attempt() < work.limits().maxAttempts()) {
            retry(work, "INFRASTRUCTURE_ERROR");
            return;
        }
        transactions.executeWithoutResult(status -> {
            if (!attemptStillActive(work)) return;
            Instant now = clock.instant();
            jdbc.update("UPDATE evaluation_case_execution SET status_name='ERROR',error_code='INFRASTRUCTURE_ERROR',"
                            + "lease_until=NULL,completed_at=? WHERE run_id=? AND case_id=? AND attempt_key=?",
                    timestamp(now), bytes(work.runId()), work.caseId(), work.attemptKey());
            jdbc.update("UPDATE evaluation_job SET status_name='DEAD',lease_until=NULL,last_error_code='INFRASTRUCTURE_ERROR',updated_at=? "
                            + "WHERE run_id=? AND case_id=?", timestamp(now), bytes(work.runId()), work.caseId());
            jdbc.update("UPDATE evaluation_case_execution c JOIN evaluation_job j "
                            + "ON j.run_id=c.run_id AND j.case_id=c.case_id "
                            + "SET c.status_name='CANCELLED',c.error_code='INFRASTRUCTURE_ERROR',c.completed_at=? "
                            + "WHERE c.run_id=? AND j.status_name='PENDING' AND c.status_name IN ('PENDING','RUNNING')",
                    timestamp(now), bytes(work.runId()));
            jdbc.update("UPDATE evaluation_job SET status_name='DEAD',last_error_code='INFRASTRUCTURE_ERROR',updated_at=? "
                            + "WHERE run_id=? AND status_name='PENDING'", timestamp(now), bytes(work.runId()));
            refresh(work.runId(), now, true);
        });
    }

    private void enforceFailureBudget(Work work, Instant now) {
        Integer failures = jdbc.queryForObject("SELECT COUNT(*) FROM evaluation_case_execution "
                + "WHERE run_id=? AND status_name IN ('FAILED','ERROR')", Integer.class, bytes(work.runId()));
        if (failures != null && failures > work.limits().failureBudget()) {
            jdbc.update("UPDATE evaluation_case_execution c JOIN evaluation_job j "
                            + "ON j.run_id=c.run_id AND j.case_id=c.case_id "
                            + "SET c.status_name='ERROR',c.error_code='FAILURE_BUDGET_EXCEEDED',c.completed_at=? "
                            + "WHERE c.run_id=? AND j.status_name='PENDING' AND c.status_name IN ('PENDING','RUNNING')",
                    timestamp(now), bytes(work.runId()));
            jdbc.update("UPDATE evaluation_job SET status_name='DONE',last_error_code='FAILURE_BUDGET_EXCEEDED',updated_at=? "
                            + "WHERE run_id=? AND status_name='PENDING'", timestamp(now), bytes(work.runId()));
        }
    }

    private boolean attemptStillActive(Work work) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM evaluation_case_execution WHERE run_id=? "
                        + "AND case_id=? AND attempt_key=? AND status_name='RUNNING'",
                Integer.class, bytes(work.runId()), work.caseId(), work.attemptKey());
        return count != null && count == 1;
    }

    private void refresh(UUID runId, Instant now, boolean infrastructureFailure) {
        Counts counts = jdbc.query("SELECT COUNT(*) total_count,"
                        + "SUM(status_name='PENDING') pending_count,SUM(status_name='RUNNING') running_count,"
                        + "SUM(status_name='PASSED') passed_count,SUM(status_name='FAILED') failed_count,"
                        + "SUM(status_name='ERROR') error_count,SUM(status_name='CANCELLED') cancelled_count "
                        + "FROM evaluation_case_execution WHERE run_id=?",
                (result, row) -> new Counts(result.getInt("total_count"), result.getInt("pending_count"),
                        result.getInt("running_count"), result.getInt("passed_count"),
                        result.getInt("failed_count"), result.getInt("error_count"),
                        result.getInt("cancelled_count")), bytes(runId)).getFirst();
        boolean cancelled = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT cancellation_requested FROM evaluation_run WHERE internal_id=?", Boolean.class, bytes(runId)));
        String terminal = infrastructureFailure ? "FAILED"
                : counts.pending() == 0 && counts.running() == 0 ? (cancelled ? "CANCELLED" : "COMPLETED") : null;
        jdbc.update("UPDATE evaluation_run SET total_count=?,pending_count=?,running_count=?,passed_count=?,failed_count=?,"
                        + "error_count=?,cancelled_count=?,status_name=COALESCE(?,status_name),"
                        + "failure_code=CASE WHEN ? THEN 'INFRASTRUCTURE_ERROR' ELSE failure_code END,"
                        + "completed_at=CASE WHEN ? IS NULL THEN completed_at ELSE ? END WHERE internal_id=?",
                counts.total(), counts.pending(), counts.running(), counts.passed(), counts.failed(), counts.error(),
                counts.cancelled(), terminal, infrastructureFailure, terminal, timestamp(now), bytes(runId));
    }

    private List<String> readStrings(String value) {
        try { return json.readValue(value, STRINGS); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("stored evaluator refs are invalid", exception); }
    }
    private List<EvaluatorDefinition> readDefinitions(String value) {
        try { return json.readValue(value, DEFINITIONS); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("stored evaluator definitions are invalid", exception); }
    }
    private JsonNode readNode(String value) {
        try { return json.readTree(value); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("stored case JSON is invalid", exception); }
    }
    private JsonNode nullableNode(String value) { return value == null ? null : readNode(value); }
    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("evaluation result is not serializable", exception); }
    }
    private static byte[] bytes(UUID value) { return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits()).putLong(value.getLeastSignificantBits()).array(); }
    private static UUID uuid(ResultSet result, String column) throws SQLException { ByteBuffer value = ByteBuffer.wrap(result.getBytes(column)); return new UUID(value.getLong(), value.getLong()); }
    private static Timestamp timestamp(Instant value) { return Timestamp.from(value); }
    private static long zero(Long value) { return value == null ? 0 : value; }

    private record Claim(Work work) { }
    private record Job(UUID id, String caseId, int attempts) { }
    private record RunBudget(boolean cancelled, long tokens, long cost) { }
    private record Counts(int total, int pending, int running, int passed, int failed, int error, int cancelled) { }
    private record Work(UUID runId, String projectId, String caseId, int attempt, String attemptKey,
                        String endpoint, String secretRef, JsonNode input, JsonNode expected,
                        boolean expectedPresent, List<String> evaluatorRefs, List<EvaluatorDefinition> evaluatorDefinitions,
                        EvaluationManagement.Limits limits, int storedAttempt) {
        Work withAttempt(int value, String key) {
            return new Work(runId, projectId, caseId, value, key, endpoint, secretRef, input, expected,
                    expectedPresent, evaluatorRefs, evaluatorDefinitions, limits, storedAttempt);
        }
    }
}
