package io.springagentops.evaluation;

import static io.springagentops.evaluation.QualityGateEngine.MissingPolicy.NOT_EVALUATED;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.CORE_CASES_MUST_PASS;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.SUCCESS_RATE_MAX_DROP_PERCENT;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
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
import io.springagentops.evaluation.QualityGateManagement.CreateGate;
import io.springagentops.evaluation.QualityGateManagement.UpdateGate;
import io.springagentops.evaluation.internal.JdbcBaselineComparisonManagement;
import io.springagentops.evaluation.internal.JdbcEvaluationManagement;
import io.springagentops.evaluation.internal.JdbcQualityGateManagement;

@Testcontainers(disabledWithoutDocker = true)
class MysqlQualityGateIntegrationTest {
    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules().build();
    private static DataSource dataSource;
    private static JdbcTemplate jdbc;
    private static TransactionTemplate transactions;

    private final Clock clock = Clock.fixed(Instant.parse("2026-07-26T02:00:00Z"), ZoneOffset.UTC);
    private final UUID datasetVersionId = UUID.randomUUID();
    private final List<QualityGateEventPort.Summary> events = new ArrayList<>();
    private JdbcEvaluationManagement evaluations;
    private BaselineComparisonManagement comparisons;
    private QualityGateManagement gates;
    private UUID comparisonId;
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
        jdbc.update("DELETE FROM quality_gate_evaluation");
        jdbc.update("DELETE FROM quality_gate_version");
        jdbc.update("DELETE FROM quality_gate");
        jdbc.update("DELETE FROM evaluation_comparison");
        jdbc.update("DELETE FROM evaluation_baseline");
        jdbc.update("DELETE FROM evaluation_output");
        jdbc.update("DELETE FROM evaluation_audit_event");
        jdbc.update("DELETE FROM evaluation_job");
        jdbc.update("DELETE FROM evaluation_case_execution");
        jdbc.update("DELETE FROM evaluation_run");
        jdbc.update("DELETE FROM evaluation_suite");
        events.clear();

        DatasetSnapshotPort snapshots = (projectId, version) -> new DatasetSnapshotPort.Snapshot(
                datasetVersionId, UUID.randomUUID(), 1, List.of(testCase("a"), testCase("b")));
        EvaluationEndpointPolicy endpoints = new EvaluationEndpointPolicy(
                host -> List.of(InetAddress.getByName("203.0.113.8")), Set.of());
        var audit = new JdbcEvaluationAuditPort(jdbc);
        evaluations = new JdbcEvaluationManagement(jdbc, transactions, JSON, clock, snapshots,
                EvaluationProperties.defaults(), endpoints, audit);
        comparisons = new JdbcBaselineComparisonManagement(jdbc, transactions, JSON, clock, audit,
                new ComparisonEngine());
        gates = new JdbcQualityGateManagement(jdbc, transactions, JSON, clock, audit,
                new QualityGateEngine(), events::add);

        UUID suiteId = evaluations.createSuite("project-alpha", "operator",
                new CreateSuite("suite", datasetVersionId, "https://agent.example/invoke", null,
                        List.of(), new Limits(1, 60, 1, 1024, 1000, 1000, 10))).id();
        UUID baselineRun = evaluations.createRun("project-alpha", "operator", "baseline", suiteId).id();
        UUID candidateRun = evaluations.createRun("project-alpha", "operator", "candidate", suiteId).id();
        complete(baselineRun, List.of("PASSED", "PASSED"), List.of("PASS", "PASS"));
        complete(candidateRun, List.of("FAILED", "PASSED"), List.of("FAIL", "PASS"));
        comparisons.setBaseline("project-alpha", "operator", suiteId, "main", baselineRun, 0);
        comparisonId = comparisons.compare("project-alpha", "operator", "comparison",
                new CreateComparison(suiteId, "main", candidateRun)).id();

        EvaluationProjectAuthorizer authorizer = new EvaluationProjectAuthorizer() {
            @Override public boolean canRead(Principal principal, String projectId) {
                return principal != null && "project-alpha".equals(projectId);
            }
            @Override public boolean canWrite(Principal principal, String projectId) {
                return canRead(principal, projectId);
            }
        };
        http = standaloneSetup(new QualityGateController(gates, authorizer))
                .setControllerAdvice(new EvaluationProblemHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(JSON)).build();
    }

    @Test
    void createVersionActivateAndDisableAreImmutableAndAudited() {
        var created = gates.create("project-alpha", "operator",
                new CreateGate("release", true, List.of(coreRule())));
        assertThat(created.activeVersion()).isEqualTo(1);
        assertThat(created.latestVersion()).isEqualTo(1);
        assertThat(created.version().enabled()).isTrue();

        var disabled = gates.update("project-alpha", "operator", created.id(),
                new UpdateGate("release", false, List.of(coreRule()), 1));
        assertThat(disabled.activeVersion()).isEqualTo(2);
        assertThat(disabled.latestVersion()).isEqualTo(2);
        assertThat(gates.getVersion("project-alpha", created.id(), 1).orElseThrow().enabled()).isTrue();

        var activated = gates.activate("project-alpha", "operator", created.id(), 1);
        assertThat(activated.activeVersion()).isEqualTo(1);
        assertThat(activated.latestVersion()).isEqualTo(2);
        assertThatThrownBy(() -> gates.update("project-alpha", "operator", created.id(),
                new UpdateGate("release", true, List.of(coreRule()), 1)))
                .isInstanceOfSatisfying(EvaluationException.class,
                        error -> assertThat(error.code()).isEqualTo("GATE_VERSION_CONFLICT"));
        assertThat(jdbc.queryForList("SELECT action_name FROM evaluation_audit_event "
                        + "WHERE resource_type='QUALITY_GATE'", String.class))
                .containsExactlyInAnyOrder("QUALITY_GATE_CREATED", "QUALITY_GATE_VERSION_CREATED",
                        "QUALITY_GATE_VERSION_ACTIVATED");
    }

    @Test
    void evaluationsRetainGateVersionAreIdempotentAndPublishSafeSummary() {
        var gate = gates.create("project-alpha", "operator",
                new CreateGate("release", true, List.of(coreRule(), successRule())));

        var failed = gates.evaluate("project-alpha", "operator", gate.id(), comparisonId);
        var replay = gates.evaluate("project-alpha", "operator", gate.id(), comparisonId);
        gates.update("project-alpha", "operator", gate.id(),
                new UpdateGate("release", false, List.of(coreRule()), 1));
        var disabled = gates.evaluate("project-alpha", "operator", gate.id(), comparisonId);
        var snapshotted = gates.evaluate(
                "project-alpha", "operator", gate.id(), 1, comparisonId);
        var stored = gates.getEvaluation("project-alpha", failed.id()).orElseThrow();

        assertThat(failed.status()).isEqualTo(QualityGateEngine.Status.FAILED);
        assertThat(failed.ruleResults()).extracting(QualityGateEngine.RuleResult::ruleId)
                .containsExactly("core", "success");
        assertThat(replay.id()).isEqualTo(failed.id());
        assertThat(replay.resultDigest()).isEqualTo(failed.resultDigest());
        assertThat(stored.gateVersion()).isEqualTo(1);
        assertThat(stored).isEqualTo(failed);
        assertThat(snapshotted.id()).isEqualTo(failed.id());
        assertThat(disabled.gateVersion()).isEqualTo(2);
        assertThat(disabled.status()).isEqualTo(QualityGateEngine.Status.NOT_EVALUATED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM quality_gate_evaluation",
                Integer.class)).isEqualTo(2);
        assertThat(events).hasSize(2);
        assertThat(events.getFirst().failedRuleIds()).containsExactly("core", "success");
        assertThat(JSON.valueToTree(events.getFirst()).toString())
                .doesNotContain("threshold", "actual", "case");
    }

    @Test
    void projectScopeIsEnforcedForGateComparisonAndHistoricalResults() {
        var gate = gates.create("project-alpha", "operator",
                new CreateGate("release", true, List.of(coreRule())));
        assertCode("PROJECT_SCOPE_MISMATCH",
                () -> gates.evaluate("project-beta", "operator", gate.id(), comparisonId));
        var result = gates.evaluate("project-alpha", "operator", gate.id(), comparisonId);

        assertThat(gates.get("project-beta", gate.id())).isEmpty();
        assertThat(gates.getEvaluation("project-beta", result.id())).isEmpty();
    }

    @Test
    void restApiManagesVersionsAndEvaluatesTheActiveVersion() throws Exception {
        String create = "{\"name\":\"release\",\"enabled\":true,\"rules\":[{\"id\":\"core\","
                + "\"type\":\"CORE_CASES_MUST_PASS\",\"missingPolicy\":\"NOT_EVALUATED\","
                + "\"caseIds\":[\"a\"]}]}";
        String json = http.perform(post("/api/v1/projects/project-alpha/quality-gates")
                        .principal(user()).contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.activeVersion").value(1))
                .andReturn().getResponse().getContentAsString();
        String gateId = JSON.readTree(json).path("id").asText();

        http.perform(put("/api/v1/projects/project-alpha/quality-gates/{gateId}", gateId)
                        .principal(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"release\",\"enabled\":false,\"expectedVersion\":1,"
                                + "\"rules\":[{\"id\":\"core\",\"type\":\"CORE_CASES_MUST_PASS\","
                                + "\"caseIds\":[\"a\"]}]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activeVersion").value(2))
                .andExpect(jsonPath("$.version.enabled").value(false));
        http.perform(post("/api/v1/projects/project-alpha/quality-gates/{gateId}/versions/1/activate", gateId)
                        .principal(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activeVersion").value(1));
        http.perform(get("/api/v1/projects/project-alpha/quality-gates/{gateId}/versions/1", gateId)
                        .principal(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rules[0].id").value("core"));

        String evaluation = http.perform(post(
                                "/api/v1/projects/project-alpha/quality-gates/{gateId}/evaluations", gateId)
                        .principal(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comparisonId\":\"" + comparisonId + "\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.gateVersion").value(1))
                .andReturn().getResponse().getContentAsString();
        String evaluationId = JSON.readTree(evaluation).path("id").asText();
        http.perform(get("/api/v1/projects/project-alpha/quality-gate-evaluations/{id}", evaluationId)
                        .principal(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.resultDigest").isString());
        http.perform(get("/api/v1/projects/project-beta/quality-gates/{gateId}", gateId).principal(user()))
                .andExpect(status().isNotFound());
    }

    private static QualityGateEngine.Rule coreRule() {
        return new QualityGateEngine.Rule("core", CORE_CASES_MUST_PASS, null,
                NOT_EVALUATED, null, Set.of("a"), null);
    }

    private static QualityGateEngine.Rule successRule() {
        return new QualityGateEngine.Rule("success", SUCCESS_RATE_MAX_DROP_PERCENT, 2.0,
                NOT_EVALUATED, null, Set.of(), null);
    }

    private void complete(UUID runId, List<String> statuses, List<String> evaluatorOutcomes) throws Exception {
        jdbc.update("UPDATE evaluation_run SET status_name='COMPLETED',pending_count=0,running_count=0,"
                        + "passed_count=?,failed_count=?,error_count=0,cancelled_count=0,completed_at=? "
                        + "WHERE internal_id=?",
                statuses.stream().filter("PASSED"::equals).count(),
                statuses.stream().filter("FAILED"::equals).count(),
                java.sql.Timestamp.from(clock.instant()), bytes(runId));
        for (int index = 0; index < statuses.size(); index++) {
            String caseId = String.valueOf((char) ('a' + index));
            var evaluator = new EvaluationManagement.EvaluatorResult(
                    "guard", evaluatorOutcomes.get(index),
                    "PASS".equals(evaluatorOutcomes.get(index)) ? 1.0 : 0.0, "fixture",
                    "guard", "FIXTURE", null, "security", "1.0.0", "b".repeat(64));
            jdbc.update("UPDATE evaluation_case_execution SET status_name=?,duration_ms=?,cost_micros=?,"
                            + "cost_currency='USD',tool_error_count=0,evaluator_results_json=?,completed_at=? "
                            + "WHERE run_id=? AND case_id=?",
                    statuses.get(index), 100L + index, 10L + index,
                    JSON.writeValueAsString(List.of(evaluator)),
                    java.sql.Timestamp.from(clock.instant()), bytes(runId), caseId);
        }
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
