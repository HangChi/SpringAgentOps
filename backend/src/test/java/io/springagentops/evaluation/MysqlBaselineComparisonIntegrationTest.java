package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import io.springagentops.dataset.DatasetSnapshotPort;
import io.springagentops.evaluation.BaselineComparisonManagement.CreateComparison;
import io.springagentops.evaluation.EvaluationManagement.CreateSuite;
import io.springagentops.evaluation.EvaluationManagement.Limits;
import io.springagentops.evaluation.internal.JdbcBaselineComparisonManagement;
import io.springagentops.evaluation.internal.JdbcEvaluationManagement;

@Testcontainers(disabledWithoutDocker = true)
class MysqlBaselineComparisonIntegrationTest {
    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules().build();
    private static DataSource dataSource;
    private static JdbcTemplate jdbc;
    private static TransactionTemplate transactions;

    private final Clock clock = Clock.fixed(Instant.parse("2026-07-22T12:00:00Z"), ZoneOffset.UTC);
    private final UUID datasetVersionId = UUID.randomUUID();
    private JdbcEvaluationManagement evaluations;
    private BaselineComparisonManagement comparisons;
    private UUID suiteId;
    private UUID baselineRunId;
    private UUID candidateRunId;
    private MockMvc http;

    @BeforeAll
    static void migrate() {
        dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway flyway = Flyway.configure().dataSource(dataSource).load();
        flyway.migrate();
        jdbc = new JdbcTemplate(dataSource);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("11");
    }

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("DELETE FROM evaluation_comparison");
        jdbc.update("DELETE FROM evaluation_baseline");
        jdbc.update("DELETE FROM evaluation_output");
        jdbc.update("DELETE FROM evaluation_audit_event");
        jdbc.update("DELETE FROM evaluation_job");
        jdbc.update("DELETE FROM evaluation_case_execution");
        jdbc.update("DELETE FROM evaluation_run");
        jdbc.update("DELETE FROM evaluation_suite");
        DatasetSnapshotPort snapshots = (projectId, version) -> new DatasetSnapshotPort.Snapshot(
                datasetVersionId, UUID.randomUUID(), 1, List.of(testCase("a"), testCase("b"), testCase("c")));
        EvaluationProperties properties = EvaluationProperties.defaults();
        EvaluationEndpointPolicy endpoints = new EvaluationEndpointPolicy(
                host -> List.of(InetAddress.getByName("203.0.113.8")), Set.of());
        var audit = new JdbcEvaluationAuditPort(jdbc);
        evaluations = new JdbcEvaluationManagement(jdbc, transactions, JSON, clock, snapshots,
                properties, endpoints, audit);
        comparisons = new JdbcBaselineComparisonManagement(jdbc, transactions, JSON, clock, audit,
                new ComparisonEngine());
        EvaluationProjectAuthorizer authorizer = new EvaluationProjectAuthorizer() {
            @Override public boolean canRead(Principal principal, String projectId) {
                return principal != null && "project-alpha".equals(projectId);
            }
            @Override public boolean canWrite(Principal principal, String projectId) {
                return canRead(principal, projectId);
            }
        };
        http = standaloneSetup(new BaselineComparisonController(comparisons, authorizer))
                .setControllerAdvice(new EvaluationProblemHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(JSON)).build();
        suiteId = evaluations.createSuite("project-alpha", "operator",
                new CreateSuite("suite", datasetVersionId, "https://agent.example/invoke", null, List.of(),
                        new Limits(1, 60, 1, 1024, 1000, 1000, 10))).id();
        baselineRunId = evaluations.createRun("project-alpha", "operator", "baseline-run", suiteId).id();
        candidateRunId = evaluations.createRun("project-alpha", "operator", "candidate-run", suiteId).id();
        complete(baselineRunId, List.of("PASSED", "FAILED", "ERROR"), "USD");
        complete(candidateRunId, List.of("FAILED", "PASSED", "CANCELLED"), "USD");
    }

    @Test
    void baselineReplacementUsesOptimisticVersionAndWritesAudit() {
        var created = comparisons.setBaseline("project-alpha", "operator", suiteId, null,
                baselineRunId, 0);
        assertThat(created.channel()).isEqualTo("main");
        assertThat(created.version()).isEqualTo(1);
        assertThat(comparisons.getBaseline("project-alpha", suiteId, "main")).contains(created);

        var replaced = comparisons.setBaseline("project-alpha", "operator", suiteId, "main",
                candidateRunId, 1);
        assertThat(replaced.version()).isEqualTo(2);
        assertThat(replaced.runId()).isEqualTo(candidateRunId);
        assertThatThrownBy(() -> comparisons.setBaseline("project-alpha", "operator", suiteId, "main",
                baselineRunId, 1)).isInstanceOfSatisfying(EvaluationException.class,
                        error -> assertThat(error.code()).isEqualTo("BASELINE_VERSION_CONFLICT"));
        assertThat(jdbc.queryForList("SELECT action_name FROM evaluation_audit_event WHERE resource_type='BASELINE'",
                String.class)).containsExactlyInAnyOrder("EVALUATION_BASELINE_SET", "EVALUATION_BASELINE_REPLACED");
    }

    @Test
    void comparisonIsPersistedIdempotentlyAndRetainsImmutableBaselineInput() {
        comparisons.setBaseline("project-alpha", "operator", suiteId, "release", baselineRunId, 0);
        CreateComparison command = new CreateComparison(suiteId, "release", candidateRunId);

        var first = comparisons.compare("project-alpha", "operator", "comparison-key", command);
        var replay = comparisons.compare("project-alpha", "operator", "comparison-key", command);
        comparisons.setBaseline("project-alpha", "operator", suiteId, "release", candidateRunId, 1);
        var stored = comparisons.getComparison("project-alpha", first.id()).orElseThrow();

        assertThat(replay.id()).isEqualTo(first.id());
        assertThat(stored.baselineRunId()).isEqualTo(baselineRunId);
        assertThat(stored.candidateRunId()).isEqualTo(candidateRunId);
        assertThat(stored.algorithmVersion()).isEqualTo(ComparisonEngine.ALGORITHM_VERSION);
        assertThat(stored.digest()).matches("[0-9a-f]{64}");
        assertThat(stored.result()).isEqualTo(first.result());
        assertThat(stored.result().caseChanges().newFailures()).containsExactly("a");
        assertThat(stored.result().caseChanges().fixed()).containsExactly("b");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM evaluation_comparison", Integer.class)).isEqualTo(1);
    }

    @Test
    void rejectsIncompleteRunsDatasetMismatchBadChannelsAndCrossProjectAccess() {
        UUID pending = evaluations.createRun("project-alpha", "operator", "pending-run", suiteId).id();
        assertCode("RUN_NOT_COMPLETED", () -> comparisons.setBaseline(
                "project-alpha", "operator", suiteId, "main", pending, 0));
        assertCode("INVALID_CHANNEL", () -> comparisons.setBaseline(
                "project-alpha", "operator", suiteId, "Main Branch", baselineRunId, 0));
        assertCode("PROJECT_SCOPE_MISMATCH", () -> comparisons.setBaseline(
                "project-beta", "operator", suiteId, "main", baselineRunId, 0));

        comparisons.setBaseline("project-alpha", "operator", suiteId, "main", baselineRunId, 0);
        jdbc.update("UPDATE evaluation_run SET dataset_version_id=? WHERE internal_id=?",
                bytes(UUID.randomUUID()), bytes(candidateRunId));
        assertCode("DATASET_VERSION_MISMATCH", () -> comparisons.compare("project-alpha", "operator",
                "mismatch", new CreateComparison(suiteId, "main", candidateRunId)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM evaluation_comparison", Integer.class)).isZero();
    }

    @Test
    void idempotencyKeyCannotBeReusedForAnotherCandidate() {
        comparisons.setBaseline("project-alpha", "operator", suiteId, "main", baselineRunId, 0);
        comparisons.compare("project-alpha", "operator", "same-key",
                new CreateComparison(suiteId, "main", candidateRunId));

        assertCode("IDEMPOTENCY_CONFLICT", () -> comparisons.compare("project-alpha", "operator", "same-key",
                new CreateComparison(suiteId, "other", candidateRunId)));
    }

    @Test
    void restApiManagesScopedBaselinesAndDurableComparisons() throws Exception {
        http.perform(put("/api/v1/projects/project-alpha/evaluation-suites/{suite}/baselines/main", suiteId)
                        .principal(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"" + baselineRunId + "\",\"expectedVersion\":0}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.channel").value("main")).andExpect(jsonPath("$.version").value(1));

        String body = "{\"suiteId\":\"" + suiteId + "\",\"channel\":\"main\",\"candidateRunId\":\""
                + candidateRunId + "\"}";
        http.perform(post("/api/v1/projects/project-alpha/evaluation-comparisons")
                        .principal(user()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_IDEMPOTENCY_KEY"));
        String json = http.perform(post("/api/v1/projects/project-alpha/evaluation-comparisons")
                        .principal(user()).header("Idempotency-Key", "rest-comparison")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.algorithmVersion").value(ComparisonEngine.ALGORITHM_VERSION))
                .andExpect(jsonPath("$.result.caseChanges.newFailures[0]").value("a"))
                .andReturn().getResponse().getContentAsString();
        String comparisonId = JSON.readTree(json).path("id").asText();

        http.perform(get("/api/v1/projects/project-alpha/evaluation-comparisons/{id}", comparisonId)
                        .principal(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.digest").isString());
        http.perform(get("/api/v1/projects/project-beta/evaluation-comparisons/{id}", comparisonId)
                        .principal(user()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    private void complete(UUID runId, List<String> statuses, String currency) throws Exception {
        jdbc.update("UPDATE evaluation_run SET status_name='COMPLETED',pending_count=0,running_count=0,"
                + "passed_count=?,failed_count=?,error_count=?,cancelled_count=?,completed_at=? WHERE internal_id=?",
                count(statuses, "PASSED"), count(statuses, "FAILED"), count(statuses, "ERROR"),
                count(statuses, "CANCELLED"), java.sql.Timestamp.from(clock.instant()), bytes(runId));
        for (int index = 0; index < statuses.size(); index++) {
            String id = String.valueOf((char) ('a' + index));
            double score = "PASSED".equals(statuses.get(index)) ? 1.0 : 0.0;
            String results = JSON.writeValueAsString(List.of(
                    new EvaluationManagement.EvaluatorResult("exact", statuses.get(index).equals("ERROR")
                            ? "ERROR" : score == 1.0 ? "PASS" : "FAIL",
                            statuses.get(index).equals("ERROR") ? null : score, "fixture")));
            jdbc.update("UPDATE evaluation_case_execution SET status_name=?,duration_ms=?,cost_micros=?,"
                            + "cost_currency=?,tool_error_count=?,evaluator_results_json=?,completed_at=? "
                            + "WHERE run_id=? AND case_id=?",
                    statuses.get(index), 100L + index, 10L + index, currency, index == 1 ? 1L : 0L,
                    results, java.sql.Timestamp.from(clock.instant()), bytes(runId), id);
        }
    }

    private static long count(List<String> values, String status) {
        return values.stream().filter(status::equals).count();
    }

    private static void assertCode(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(EvaluationException.class,
                error -> assertThat(error.code()).isEqualTo(code));
    }

    private static DatasetSnapshotPort.TestCase testCase(String id) {
        JsonNode empty = JSON.createObjectNode();
        return new DatasetSnapshotPort.TestCase(id, id, empty, null, false, empty, List.of(), true);
    }

    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }

    private static Principal user() { return () -> "operator"; }
}
