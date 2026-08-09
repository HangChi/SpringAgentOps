package io.springagentops.dataset;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.springagentops.dataset.internal.JdbcDatasetManagement;
import io.springagentops.dataset.internal.JdbcDatasetSnapshotPort;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@Testcontainers(disabledWithoutDocker = true)
final class MysqlDatasetManagementIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
    private static DataSource dataSource;
    private static JdbcTemplate jdbc;

    private final DatasetProperties properties = DatasetProperties.defaults();
    private JdbcDatasetManagement datasets;
    private DatasetVersionReferencePort references;
    private MockMvc http;
    private String allowedProject;

    @BeforeAll
    static void migrate() {
        dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway flyway = Flyway.configure().dataSource(dataSource).load();
        flyway.migrate();
        jdbc = new JdbcTemplate(dataSource);
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("12");
    }

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM dataset_audit_event");
        jdbc.update("DELETE FROM dataset_test_case");
        jdbc.update("DELETE FROM dataset_version");
        jdbc.update("DELETE FROM dataset_record");
        references = (projectId, versionId) -> false;
        datasets = management(references);
        allowedProject = "project-alpha";
        DatasetProjectAuthorizer authorizer = new DatasetProjectAuthorizer() {
            @Override public boolean canRead(Principal principal, String projectId) {
                return principal != null && allowedProject.equals(projectId);
            }
            @Override public boolean canWrite(Principal principal, String projectId) {
                return canRead(principal, projectId);
            }
        };
        http = standaloneSetup(new DatasetController(datasets, authorizer))
                .setControllerAdvice(new DatasetProblemHandler())
                .setMessageConverters(
                        new ByteArrayHttpMessageConverter(),
                        new MappingJackson2HttpMessageConverter(JSON))
                .build();
    }

    @Test
    void createListArchiveAndCrossProjectReadsStayScoped() throws Exception {
        String body = http.perform(post("/api/v1/projects/project-alpha/datasets")
                        .principal(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Regression set\",\"description\":\"critical\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        String id = JSON.readTree(body).path("id").asText();

        http.perform(patch("/api/v1/projects/project-alpha/datasets/" + id)
                        .principal(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed set\",\"description\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Renamed set"));

        http.perform(get("/api/v1/projects/project-alpha/datasets").principal(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        allowedProject = "project-beta";
        http.perform(get("/api/v1/projects/project-alpha/datasets/" + id).principal(user()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        allowedProject = "project-alpha";
        http.perform(post("/api/v1/projects/project-alpha/datasets/" + id + "/archive")
                        .principal(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ARCHIVED"));
        http.perform(get("/api/v1/projects/project-alpha/datasets").principal(user()))
                .andExpect(jsonPath("$.items.length()").value(0));
        http.perform(get("/api/v1/projects/project-alpha/datasets/" + id).principal(user()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    void filteredListUsesStableBoundedCursors() {
        create("Checkout regressions A");
        create("Checkout regressions B");
        create("Billing regressions");
        DatasetManagement.DatasetFilters firstFilter = new DatasetManagement.DatasetFilters(
                "checkout", DatasetManagement.DatasetStatus.ACTIVE, 1, null);

        DatasetManagement.DatasetPage first = datasets.list("project-alpha", firstFilter);
        DatasetManagement.DatasetPage second = datasets.list("project-alpha",
                new DatasetManagement.DatasetFilters("checkout", DatasetManagement.DatasetStatus.ACTIVE,
                        1, first.nextCursor()));

        assertThat(first.items()).singleElement();
        assertThat(first.nextCursor()).isNotBlank();
        assertThat(second.items()).singleElement();
        assertThat(second.items().getFirst().id()).isNotEqualTo(first.items().getFirst().id());
        assertThatThrownBy(() -> datasets.list("project-alpha",
                new DatasetManagement.DatasetFilters("billing", DatasetManagement.DatasetStatus.ACTIVE,
                        1, first.nextCursor())))
                .isInstanceOf(DatasetException.class)
                .extracting(error -> ((DatasetException) error).code())
                .isEqualTo("INVALID_CURSOR");
    }

    @Test
    void invalidJsonlReturnsPreciseLineAndCommitsNoVersionOrCase() throws Exception {
        UUID datasetId = create("Atomic import");
        String invalid = java.util.stream.IntStream.rangeClosed(1, 16)
                .mapToObj(index -> "{\"id\":\"ok-" + index
                        + "\",\"name\":\"ok\",\"input\":{}}")
                .collect(java.util.stream.Collectors.joining("\n", "", "\n"))
                + "{\"id\":\"bad\",\"name\":7,\"input\":{}}\n";

        http.perform(post(path(datasetId) + "/versions/import")
                        .principal(user()).header("Idempotency-Key", "invalid-import")
                        .contentType("application/x-ndjson;version=1").content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_JSONL"))
                .andExpect(jsonPath("$.errors[0].line").value(17))
                .andExpect(jsonPath("$.errors[0].path").value("/name"))
                .andExpect(jsonPath("$.errors[0].code").value("TYPE"));
        assertThat(count("dataset_version")).isZero();
        assertThat(count("dataset_test_case")).isZero();
    }

    @Test
    void unsupportedJsonlVersionIsRejectedBeforeStorage() throws Exception {
        UUID datasetId = create("Versioned format");

        http.perform(post(path(datasetId) + "/versions/import")
                        .principal(user()).header("Idempotency-Key", "future")
                        .contentType("application/x-ndjson;version=2").content(cases("case-1")))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_VERSION"));
        assertThat(count("dataset_version")).isZero();
    }

    @Test
    void validImportIsIdempotentPublishedVersionsAreImmutableAndExportRoundTrips() {
        UUID datasetId = create("Round trip");
        byte[] payload = cases("case-b", "case-a");

        DatasetManagement.Version first = datasets.importVersion(
                "project-alpha", "user-123", datasetId, "import-1", payload);
        DatasetManagement.Version replay = datasets.importVersion(
                "project-alpha", "user-123", datasetId, "import-1", payload);
        DatasetManagement.Version published = datasets.publish(
                "project-alpha", "user-123", datasetId, first.number());
        byte[] exported = datasets.exportVersion("project-alpha", datasetId, published.number());
        DatasetManagement.Version second = datasets.importVersion(
                "project-alpha", "user-123", datasetId, "import-2", exported);

        assertThat(replay.id()).isEqualTo(first.id());
        assertThat(published.state()).isEqualTo(DatasetManagement.VersionState.PUBLISHED);
        assertThat(second.number()).isEqualTo(2);
        assertThat(new String(exported, StandardCharsets.UTF_8))
                .startsWith("{\"id\":\"case-a\"");
        assertThatThrownBy(() -> datasets.replaceDraft(
                "project-alpha", "user-123", datasetId, 1, cases("changed")))
                .isInstanceOf(DatasetException.class)
                .hasMessageContaining("published");
    }

    @Test
    void publishedSnapshotPortPreservesOrderedStructuredCases() {
        UUID datasetId = create("Runner snapshot");
        DatasetManagement.Version draft = datasets.importVersion(
                "project-alpha", "user-123", datasetId, "snapshot", cases("case-b", "case-a"));
        DatasetManagement.Version published = datasets.publish(
                "project-alpha", "user-123", datasetId, draft.number());

        DatasetSnapshotPort.Snapshot snapshot = new JdbcDatasetSnapshotPort(jdbc, JSON)
                .loadPublished("project-alpha", published.id());

        assertThat(snapshot.versionId()).isEqualTo(published.id());
        assertThat(snapshot.datasetId()).isEqualTo(datasetId);
        assertThat(snapshot.cases()).extracting(DatasetSnapshotPort.TestCase::id)
                .containsExactly("case-a", "case-b");
        assertThat(snapshot.cases().getFirst().input().path("value").asText()).isEqualTo("case-a");
    }

    @Test
    void reusingImportKeyWithDifferentPayloadIsAConflict() {
        UUID datasetId = create("Conflict");
        datasets.importVersion("project-alpha", "user-123", datasetId, "same", cases("one"));

        assertThatThrownBy(() -> datasets.importVersion(
                "project-alpha", "user-123", datasetId, "same", cases("two")))
                .isInstanceOf(DatasetException.class)
                .extracting(error -> ((DatasetException) error).code())
                .isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(count("dataset_version")).isEqualTo(1);
    }

    @Test
    void concurrentImportsAllocateUniqueMonotonicVersionNumbers() throws Exception {
        UUID datasetId = create("Concurrent");
        int count = 12;
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(count);
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                int value = index;
                calls.add(() -> {
                    ready.countDown();
                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                    return datasets.importVersion("project-alpha", "user-123", datasetId,
                            "key-" + value, cases("case-" + value)).number();
                });
            }
            List<Future<Integer>> futures = calls.stream().map(pool::submit).toList();
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Integer> versions = new ArrayList<>();
            for (Future<Integer> future : futures) {
                versions.add(future.get(30, TimeUnit.SECONDS));
            }
            assertThat(versions).containsExactlyInAnyOrderElementsOf(
                    java.util.stream.IntStream.rangeClosed(1, count).boxed().toList());
        }
        finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void referencedDraftCannotBeReplacedAndCopyUsesPublishedSnapshot() {
        UUID source = create("Source");
        DatasetManagement.Version draft = datasets.importVersion(
                "project-alpha", "user-123", source, "source", cases("stable"));
        datasets.publish("project-alpha", "user-123", source, draft.number());
        DatasetManagement.DatasetSummary copy = datasets.copy(
                "project-alpha", "user-123", source,
                new DatasetManagement.CopyDataset("Copy", null, 1));
        JdbcDatasetManagement guarded = management((project, versionId) -> true);

        UUID draftDataset = create("Guarded");
        DatasetManagement.Version guardedDraft = guarded.importVersion(
                "project-alpha", "user-123", draftDataset, "guarded", cases("original"));
        assertThatThrownBy(() -> guarded.replaceDraft(
                "project-alpha", "user-123", draftDataset, guardedDraft.number(), cases("changed")))
                .isInstanceOf(DatasetException.class)
                .extracting(error -> ((DatasetException) error).code())
                .isEqualTo("VERSION_REFERENCED");
        assertThat(datasets.listVersions("project-alpha", copy.id()))
                .singleElement().satisfies(version -> {
                    assertThat(version.number()).isEqualTo(1);
                    assertThat(version.state()).isEqualTo(DatasetManagement.VersionState.PUBLISHED);
                    assertThat(version.caseCount()).isEqualTo(1);
                });
    }

    @Test
    void auditSummariesContainNoCasePayload() {
        UUID datasetId = create("Safe audit");
        String canary = "never-log-this-secret";
        DatasetManagement.Version version = datasets.importVersion(
                "project-alpha", "user-123", datasetId, "audit", cases(canary));
        datasets.publish("project-alpha", "user-123", datasetId, version.number());

        List<String> summaries = jdbc.queryForList(
                "SELECT CONCAT(before_summary, after_summary) FROM dataset_audit_event", String.class);
        assertThat(summaries).isNotEmpty().allMatch(summary -> !summary.contains(canary));
        assertThat(summaries).anyMatch(summary -> summary.contains("caseCount"));
    }

    private JdbcDatasetManagement management(DatasetVersionReferencePort referencePort) {
        return new JdbcDatasetManagement(
                jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                JSON,
                new DatasetJsonlCodec(JSON, properties),
                Clock.fixed(Instant.parse("2026-07-22T06:00:00Z"), ZoneOffset.UTC),
                referencePort,
                new io.springagentops.dataset.internal.JdbcDatasetAuditPort(jdbc));
    }

    private UUID create(String name) {
        return datasets.create("project-alpha", "user-123",
                new DatasetManagement.CreateDataset(name, null)).id();
    }

    private static byte[] cases(String... ids) {
        return java.util.Arrays.stream(ids)
                .map(id -> "{\"id\":\"" + id + "\",\"name\":\"" + id
                        + "\",\"input\":{\"value\":\"" + id + "\"}}")
                .collect(java.util.stream.Collectors.joining("\n", "", "\n"))
                .getBytes(StandardCharsets.UTF_8);
    }

    private String path(UUID datasetId) {
        return "/api/v1/projects/project-alpha/datasets/" + datasetId;
    }

    private static Principal user() {
        return () -> "user-123";
    }

    private static int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
