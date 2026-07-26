package io.springagentops.trace.query;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.springagentops.ingestion.TraceWritePort;
import io.springagentops.trace.LocalFileContentStore;
import io.springagentops.trace.internal.JdbcTraceStore;
import io.springagentops.trace.query.internal.JdbcTraceQueryRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@Testcontainers(disabledWithoutDocker = true)
final class MysqlTraceQueryRepositoryIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ObjectMapper HTTP_JSON = JsonMapper.builder()
            .findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();
    private static DataSource dataSource;
    private static JdbcTemplate jdbc;

    @TempDir
    private Path contentRoot;

    private JdbcTraceStore writes;
    private JdbcTraceQueryRepository queries;
    private LocalFileContentStore contentStore;
    private MockMvc http;
    private String allowedProject;

    @BeforeAll
    static void migrate() {
        dataSource = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway.configure().dataSource(dataSource).target("2").load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        seedLegacyV2ProjectionSource();
        Flyway full = Flyway.configure().dataSource(dataSource).load();
        full.migrate();
        assertThat(full.info().current().getVersion().getVersion()).isEqualTo("10");
        assertThat(jdbc.queryForMap("SELECT service_name, environment_name, agent_name, "
                + "status_code, duration_ms, token_count FROM trace_record "
                + "WHERE project_id = 'migration-project'"))
                .containsEntry("service_name", "legacy-service")
                .containsEntry("environment_name", "staging")
                .containsEntry("agent_name", "legacy-agent")
                .containsEntry("status_code", "ERROR")
                .containsEntry("duration_ms", 2_000L)
                .containsEntry("token_count", 10L);
    }

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM storage_outbox");
        jdbc.update("DELETE FROM content_reference");
        jdbc.update("DELETE FROM span_record");
        jdbc.update("DELETE FROM trace_record");
        contentStore = new LocalFileContentStore(contentRoot);
        writes = new JdbcTraceStore(
                jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                JSON,
                contentStore,
                Clock.fixed(Instant.parse("2026-07-22T03:00:00Z"), ZoneOffset.UTC));
        queries = new JdbcTraceQueryRepository(jdbc, JSON);
        allowedProject = "project-alpha";
        ProjectAccessAuthorizer authorizer = (principal, projectId) ->
                principal != null && projectId.equals(allowedProject);
        http = standaloneSetup(new TraceQueryController(
                queries,
                contentStore,
                authorizer,
                new io.springagentops.trace.query.internal.CursorCodec(
                        "005-trace-query-test-secret-with-32-bytes".getBytes()),
                Clock.fixed(Instant.parse("2026-07-21T00:00:00Z"), ZoneOffset.UTC)))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(HTTP_JSON))
                .build();
    }

    @Test
    void emptyProjectReturnsEmptyPage() {
        TraceQueryRepository.Page page = queries.list(
                "project-empty", filter(null, null, null, null, null, null, null, null), null, 50);

        assertThat(page.items()).isEmpty();
        assertThat(page.next()).isNull();
    }

    @Test
    void stableDescendingCursorHasNoDuplicatesOrOmissions() throws Exception {
        write("project-alpha", traceA());
        write("project-alpha", traceB());
        write("project-alpha", traceC());
        write("project-beta", traceC());
        TraceQueryRepository.Filter filter = filter(null, null, null, null, null, null, null, null);

        TraceQueryRepository.Page first = queries.list("project-alpha", filter, null, 2);
        TraceQueryRepository.Page second = queries.list("project-alpha", filter, first.next(), 2);

        assertThat(first.items()).extracting(TraceQueryRepository.TraceListItem::traceId)
                .containsExactly(
                        "6bf92f3577b34da6a3ce929d0e0e4736",
                        "5bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(second.items()).extracting(TraceQueryRepository.TraceListItem::traceId)
                .containsExactly("4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(second.next()).isNull();
    }

    @Test
    void combinedFiltersUseExplicitTraceAndSpanProjections() throws Exception {
        write("project-alpha", traceA());
        write("project-alpha", traceB());

        TraceQueryRepository.Page page = queries.list("project-alpha", filter(
                "ERROR", "production", "billing-service", "billing-agent",
                "claude-4", "refund", 4_000L,
                "5bf92f3577b34da6a3ce929d0e0e4736"), null, 50);

        assertThat(page.items()).singleElement().satisfies(item -> {
            assertThat(item.traceId()).isEqualTo("5bf92f3577b34da6a3ce929d0e0e4736");
            assertThat(item.serviceName()).isEqualTo("billing-service");
            assertThat(item.environment()).isEqualTo("production");
            assertThat(item.agent()).isEqualTo("billing-agent");
            assertThat(item.status()).isEqualTo("ERROR");
            assertThat(item.durationMs()).isEqualTo(5_000L);
            assertThat(item.tokenCount()).isEqualTo(30L);
        });
    }

    @Test
    void detailReturnsDeterministicFlatSpansAndMarksMissingParentAsOrphan() throws Exception {
        ObjectNode trace = traceA();
        ((ObjectNode) trace.path("spans").path(1))
                .put("parentSpanId", "ffffffffffffffff");
        write("project-alpha", trace);

        TraceQueryRepository.TraceDetail detail = queries.findDetail(
                "project-alpha", "4bf92f3577b34da6a3ce929d0e0e4736").orElseThrow();

        assertThat(detail.spans()).extracting(TraceQueryRepository.SpanDetail::spanId)
                .containsExactly(
                        "00f067aa0ba902b7",
                        "b7ad6b7169203331",
                        "3c2f159ae72e4f10");
        assertThat(detail.spans()).extracting(TraceQueryRepository.SpanDetail::relation)
                .containsExactly("ROOT", "ORPHAN", "CHILD");
        assertThat(queries.findDetail(
                "project-beta", "4bf92f3577b34da6a3ce929d0e0e4736")).isEmpty();
    }

    @Test
    void parentCycleIsDiagnosedWithoutRecursiveFailure() throws Exception {
        ObjectNode trace = traceA();
        ((ObjectNode) trace.path("spans").path(0))
                .put("parentSpanId", "b7ad6b7169203331");
        ((ObjectNode) trace.path("spans").path(1))
                .put("parentSpanId", "00f067aa0ba902b7");
        write("project-alpha", trace);

        TraceQueryRepository.TraceDetail detail = queries.findDetail(
                "project-alpha", "4bf92f3577b34da6a3ce929d0e0e4736").orElseThrow();

        assertThat(detail.spans().subList(0, 2))
                .allMatch(span -> "ORPHAN".equals(span.relation()));
    }

    @Test
    void contentDescriptorsDistinguishNotCapturedAvailableExpiredAndDeleted() throws Exception {
        ObjectNode trace = traceA();
        ObjectNode root = (ObjectNode) trace.path("spans").path(0);
        root.set("input", captured(""));
        root.set("output", captured("visible-value"));
        write("project-alpha", trace);

        TraceQueryRepository.ContentDescriptor input = queries.findContent(
                "project-alpha",
                trace.path("traceId").asText(),
                root.path("spanId").asText(),
                TraceQueryRepository.ContentSlot.INPUT).orElseThrow();
        assertThat(input.state()).isEqualTo(TraceQueryRepository.ContentState.AVAILABLE);
        assertThat(contentStore.read(new io.springagentops.trace.ContentStore.ContentReference(
                input.opaqueReference()))).isPresent();
        assertThat(queries.findContent(
                "project-alpha",
                trace.path("traceId").asText(),
                root.path("spanId").asText(),
                TraceQueryRepository.ContentSlot.STACK_TRACE).orElseThrow().state())
                .isEqualTo(TraceQueryRepository.ContentState.NOT_CAPTURED);

        jdbc.update("UPDATE content_reference SET status = 'DELETE_PENDING' "
                + "WHERE project_id = 'project-alpha' AND content_kind = 'OUTPUT'");
        assertThat(queries.findContent(
                "project-alpha", trace.path("traceId").asText(), root.path("spanId").asText(),
                TraceQueryRepository.ContentSlot.OUTPUT).orElseThrow().state())
                .isEqualTo(TraceQueryRepository.ContentState.EXPIRED);
        jdbc.update("UPDATE content_reference SET status = 'DELETED' "
                + "WHERE project_id = 'project-alpha' AND content_kind = 'OUTPUT'");
        assertThat(queries.findContent(
                "project-alpha", trace.path("traceId").asText(), root.path("spanId").asText(),
                TraceQueryRepository.ContentSlot.OUTPUT).orElseThrow().state())
                .isEqualTo(TraceQueryRepository.ContentState.DELETED);
        assertThat(queries.findContent(
                "project-beta", trace.path("traceId").asText(), root.path("spanId").asText(),
                TraceQueryRepository.ContentSlot.INPUT)).isEmpty();
    }

    @Test
    void httpListPaginatesWithoutReturningSpanOrContentPayloads() throws Exception {
        write("project-alpha", traceA());
        write("project-alpha", traceB());

        String firstBody = http.perform(get("/api/v1/projects/project-alpha/traces")
                        .principal(principal())
                        .queryParam("from", "2026-07-19T00:00:00Z")
                        .queryParam("to", "2026-07-23T00:00:00Z")
                        .queryParam("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.nextCursor").isString())
                .andExpect(jsonPath("$.items[0].spans").doesNotExist())
                .andExpect(jsonPath("$.items[0].value").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String cursor = JSON.readTree(firstBody).path("nextCursor").asText();

        http.perform(get("/api/v1/projects/project-alpha/traces")
                        .principal(principal())
                        .queryParam("from", "2026-07-19T00:00:00Z")
                        .queryParam("to", "2026-07-23T00:00:00Z")
                        .queryParam("limit", "1")
                        .queryParam("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].traceId")
                        .value("4bf92f3577b34da6a3ce929d0e0e4736"))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void httpRejectsTamperedCursorAndHidesUnauthorizedResources() throws Exception {
        write("project-alpha", traceA());
        String query = "?from=2026-07-19T00:00:00Z&to=2026-07-23T00:00:00Z";

        http.perform(get("/api/v1/projects/project-alpha/traces" + query)
                        .principal(principal())
                        .queryParam("cursor", "tampered.cursor"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        http.perform(get("/api/v1/projects/project-alpha/traces/"
                        + "4bf92f3577b34da6a3ce929d0e0e4736"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        allowedProject = "project-beta";
        http.perform(get("/api/v1/projects/project-alpha/traces/"
                        + "4bf92f3577b34da6a3ce929d0e0e4736").principal(principal()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void defaultWindowValidationAndCursorFilterBindingAreEnforced() throws Exception {
        write("project-alpha", traceA());
        ObjectNode old = traceC();
        old.put("startedAt", "2026-07-19T23:00:00Z");
        old.put("endedAt", "2026-07-19T23:00:01Z");
        write("project-alpha", old);

        http.perform(get("/api/v1/projects/project-alpha/traces")
                        .principal(principal()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.queryWindow.from").value("2026-07-20T00:00:00Z"))
                .andExpect(jsonPath("$.queryWindow.to").value("2026-07-21T00:00:00Z"));
        http.perform(get("/api/v1/projects/project-alpha/traces")
                        .principal(principal())
                        .queryParam("from", "2026-06-01T00:00:00Z")
                        .queryParam("to", "2026-07-21T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_QUERY"));

        write("project-alpha", traceB());
        String body = http.perform(get("/api/v1/projects/project-alpha/traces")
                        .principal(principal())
                        .queryParam("from", "2026-07-19T00:00:00Z")
                        .queryParam("to", "2026-07-23T00:00:00Z")
                        .queryParam("limit", "1"))
                .andReturn().getResponse().getContentAsString();
        String cursor = JSON.readTree(body).path("nextCursor").asText();
        http.perform(get("/api/v1/projects/project-alpha/traces")
                        .principal(principal())
                        .queryParam("from", "2026-07-19T00:00:00Z")
                        .queryParam("to", "2026-07-23T00:00:00Z")
                        .queryParam("status", "ERROR")
                        .queryParam("cursor", cursor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
    }

    @Test
    void queryCountsIndexPlanAndLocalP95BudgetsStayBounded() throws Exception {
        write("project-alpha", traceA());
        seedPerformanceTraces(1_000);
        CountingJdbcTemplate counting = new CountingJdbcTemplate(dataSource);
        JdbcTraceQueryRepository observed = new JdbcTraceQueryRepository(counting, JSON);

        observed.list("perf-project", filter(null, null, null, null, null, null, null, null), null, 50);
        assertThat(counting.count()).isEqualTo(1);
        counting.reset();
        observed.findDetail("project-alpha", "4bf92f3577b34da6a3ce929d0e0e4736").orElseThrow();
        assertThat(counting.count()).isEqualTo(3);

        String index = jdbc.queryForObject("EXPLAIN SELECT external_trace_id, started_at "
                        + "FROM trace_record FORCE INDEX (idx_trace_project_started) "
                        + "WHERE project_id = ? AND started_at >= ? AND started_at < ? "
                        + "ORDER BY started_at DESC, external_trace_id DESC LIMIT 51",
                (result, row) -> result.getString("key"),
                "perf-project", LocalDateTime.parse("2026-07-19T00:00:00"),
                LocalDateTime.parse("2026-07-23T00:00:00"));
        assertThat(index).isEqualTo("idx_trace_project_started");

        for (int warmup = 0; warmup < 5; warmup++) {
            queries.list("perf-project", filter(null, null, null, null, null, null, null, null), null, 50);
        }
        List<Duration> listDurations = new ArrayList<>();
        List<Duration> detailDurations = new ArrayList<>();
        for (int sample = 0; sample < 20; sample++) {
            Instant start = Instant.now();
            queries.list("perf-project", filter(null, null, null, null, null, null, null, null), null, 50);
            listDurations.add(Duration.between(start, Instant.now()));
            start = Instant.now();
            queries.findDetail("project-alpha", "4bf92f3577b34da6a3ce929d0e0e4736").orElseThrow();
            detailDurations.add(Duration.between(start, Instant.now()));
        }
        assertThat(p95(listDurations)).isLessThan(Duration.ofMillis(500));
        assertThat(p95(detailDurations)).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    void httpDetailReturnsFlatSpansAndContentUsesNoStoreWithEmptyState() throws Exception {
        ObjectNode trace = traceA();
        ObjectNode root = (ObjectNode) trace.path("spans").path(0);
        root.set("input", captured(""));
        root.set("output", captured("visible-value"));
        write("project-alpha", trace);
        String base = "/api/v1/projects/project-alpha/traces/"
                + trace.path("traceId").asText();

        http.perform(get(base).principal(principal()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spans.length()").value(3))
                .andExpect(jsonPath("$.spans[0].relation").value("ROOT"));
        String contentBase = base + "/spans/" + root.path("spanId").asText() + "/contents/";
        http.perform(get(contentBase + "input").principal(principal()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(jsonPath("$.state").value("CAPTURED_EMPTY"))
                .andExpect(jsonPath("$.value").value(""));
        http.perform(get(contentBase + "output").principal(principal()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(jsonPath("$.state").value("AVAILABLE"))
                .andExpect(jsonPath("$.value").value("visible-value"));
        jdbc.update("UPDATE content_reference SET status = 'STAGED' "
                + "WHERE project_id = 'project-alpha' AND content_kind = 'OUTPUT'");
        http.perform(get(base).principal(principal()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spans[0].contentAvailability.output").value("EXPIRED"));
        http.perform(get(contentBase + "output").principal(principal()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(jsonPath("$.code").value("CONTENT_UNAVAILABLE"));
        http.perform(get(contentBase + "stackTrace").principal(principal()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("NOT_CAPTURED"))
                .andExpect(jsonPath("$.value").doesNotExist());
    }

    private TraceQueryRepository.Filter filter(
            String status,
            String environment,
            String service,
            String agent,
            String model,
            String tool,
            Long minDuration,
            String traceId) {
        return new TraceQueryRepository.Filter(
                Instant.parse("2026-07-19T00:00:00Z"),
                Instant.parse("2026-07-23T00:00:00Z"),
                status, environment, service, agent, model, tool, minDuration, traceId);
    }

    private void write(String projectId, ObjectNode trace) throws Exception {
        JsonNode batch = fixture();
        writes.write(new TraceWritePort.TraceWriteCommand(
                projectId,
                batch.path("source"),
                trace.path("_resource"),
                withoutResource(trace),
                "sha-256:v1",
                "0".repeat(64)));
    }

    private static ObjectNode withoutResource(ObjectNode source) {
        ObjectNode trace = source.deepCopy();
        trace.remove("_resource");
        return trace;
    }

    private static ObjectNode traceA() throws Exception {
        ObjectNode trace = fixture().path("traces").path(0).deepCopy();
        trace.set("_resource", fixture().path("resource").deepCopy());
        return trace;
    }

    private static ObjectNode traceB() throws Exception {
        ObjectNode trace = traceA();
        trace.put("traceId", "5bf92f3577b34da6a3ce929d0e0e4736");
        trace.put("startedAt", "2026-07-20T11:00:00Z");
        trace.put("endedAt", "2026-07-20T11:00:05Z");
        ((ObjectNode) trace.path("status")).put("code", "ERROR");
        ObjectNode resource = (ObjectNode) trace.path("_resource");
        resource.put("serviceName", "billing-service");
        resource.put("environment", "production");
        ObjectNode agent = (ObjectNode) trace.path("spans").path(0).path("attributes");
        agent.put("gen_ai.agent.name", "billing-agent");
        ObjectNode model = (ObjectNode) trace.path("spans").path(1).path("attributes");
        model.put("gen_ai.request.model", "claude-4");
        model.put("gen_ai.usage.input_tokens", 20);
        model.put("gen_ai.usage.output_tokens", 10);
        ObjectNode tool = (ObjectNode) trace.path("spans").path(2).path("attributes");
        tool.put("gen_ai.tool.name", "refund");
        return trace;
    }

    private static ObjectNode traceC() throws Exception {
        ObjectNode trace = traceA();
        trace.put("traceId", "6bf92f3577b34da6a3ce929d0e0e4736");
        trace.put("startedAt", "2026-07-20T12:00:00Z");
        trace.put("endedAt", "2026-07-20T12:00:01Z");
        return trace;
    }

    private static ObjectNode captured(String value) {
        ObjectNode content = JSON.createObjectNode();
        content.put("state", "CAPTURED");
        content.put("mediaType", "text/plain");
        content.put("value", value);
        return content;
    }

    private static Principal principal() {
        return () -> "user-123";
    }

    private void seedPerformanceTraces(int count) {
        String sql = "INSERT INTO trace_record (internal_id, project_id, external_trace_id, "
                + "root_span_id, completion, started_at, ended_at, source_json, resource_json, "
                + "trace_metadata_json, created_at, updated_at, service_name, environment_name, "
                + "agent_name, status_code, duration_ms, token_count) "
                + "VALUES (?, 'perf-project', ?, NULL, 'COMPLETE', ?, ?, '{}', '{}', '{}', ?, ?, "
                + "'perf-service', 'load', 'perf-agent', 'OK', 10, 0)";
        List<Object[]> rows = new ArrayList<>(count);
        LocalDateTime base = LocalDateTime.parse("2026-07-20T00:00:00");
        for (int index = 1; index <= count; index++) {
            LocalDateTime started = base.plusSeconds(index);
            rows.add(new Object[] {
                    binaryId(1, index), binaryId(2, index), started, started.plusNanos(10_000_000),
                    started, started
            });
        }
        jdbc.batchUpdate(sql, rows);
    }

    private static byte[] binaryId(long namespace, long sequence) {
        return ByteBuffer.allocate(16).putLong(namespace).putLong(sequence).array();
    }

    private static Duration p95(List<Duration> samples) {
        List<Duration> sorted = samples.stream().sorted().toList();
        int index = (int) Math.ceil(sorted.size() * 0.95) - 1;
        return sorted.get(index);
    }

    private static void seedLegacyV2ProjectionSource() {
        jdbc.update("INSERT INTO trace_record (internal_id, project_id, external_trace_id, root_span_id, "
                + "completion, started_at, ended_at, source_json, resource_json, trace_metadata_json, "
                + "created_at, updated_at) VALUES (UNHEX(?), 'migration-project', UNHEX(?), UNHEX(?), "
                + "'COMPLETE', '2026-07-20 10:00:00', '2026-07-20 10:00:02', '{}', ?, ?, "
                + "'2026-07-20 10:00:00', '2026-07-20 10:00:02')",
                "11".repeat(16), "22".repeat(16), "33".repeat(8),
                "{\"serviceName\":\"legacy-service\",\"environment\":\"staging\"}",
                "{\"status\":{\"code\":\"ERROR\"}}");
        jdbc.update("INSERT INTO span_record (internal_id, trace_internal_id, project_id, "
                + "external_trace_id, external_span_id, parent_span_id, canonical_digest, "
                + "digest_algorithm, span_type, started_at, ended_at, span_json, created_at) "
                + "VALUES (UNHEX(?), UNHEX(?), 'migration-project', UNHEX(?), UNHEX(?), NULL, "
                + "UNHEX(?), 'sha-256:v1', 'AGENT', '2026-07-20 10:00:00', "
                + "'2026-07-20 10:00:02', ?, '2026-07-20 10:00:00')",
                "44".repeat(16), "11".repeat(16), "22".repeat(16), "33".repeat(8),
                "55".repeat(32),
                "{\"attributes\":{\"gen_ai.agent.name\":\"legacy-agent\","
                        + "\"gen_ai.request.model\":\"legacy-model\","
                        + "\"gen_ai.tool.name\":\"legacy-tool\","
                        + "\"gen_ai.usage.input_tokens\":4,"
                        + "\"gen_ai.usage.output_tokens\":6}}");
    }

    private static final class CountingJdbcTemplate extends JdbcTemplate {
        private final AtomicInteger queries = new AtomicInteger();

        private CountingJdbcTemplate(DataSource source) {
            super(source);
        }

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... arguments) {
            queries.incrementAndGet();
            return super.query(sql, rowMapper, arguments);
        }

        @Override
        public void query(String sql, RowCallbackHandler handler, Object... arguments) {
            queries.incrementAndGet();
            super.query(sql, handler, arguments);
        }

        private int count() {
            return queries.get();
        }

        private void reset() {
            queries.set(0);
        }
    }

    private static JsonNode fixture() throws Exception {
        try (InputStream input = MysqlTraceQueryRepositoryIntegrationTest.class.getClassLoader()
                .getResourceAsStream("contracts/001/examples/valid-trace-batch.json")) {
            if (input == null) {
                throw new IllegalStateException("missing canonical fixture");
            }
            return JSON.readTree(input);
        }
    }
}
