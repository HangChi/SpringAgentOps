package io.springagentops.trace;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.springagentops.ingestion.IdempotencyPort;
import io.springagentops.ingestion.TraceWritePort;
import io.springagentops.trace.internal.JdbcRequestIdempotencyStore;
import io.springagentops.trace.internal.JdbcRetentionJobStore;
import io.springagentops.trace.internal.JdbcTraceRetentionService;
import io.springagentops.trace.internal.JdbcTraceStore;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
final class MysqlTraceStorageIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-07-22T03:00:00Z"), ZoneOffset.UTC);
    private static DataSource dataSource;
    private static JdbcTemplate jdbc;

    @TempDir
    private Path contentRoot;

    private JdbcTraceStore store;

    @BeforeAll
    static void migrateFromPreviousSchemaVersion() {
        dataSource = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway.configure().dataSource(dataSource).target("1").load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = DATABASE() AND table_name = 'span_record'",
                Integer.class)).isEqualTo(1);
        Flyway full = Flyway.configure().dataSource(dataSource).load();
        full.migrate();
        assertThat(full.info().current().getVersion().getVersion()).isEqualTo("10");
    }

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM storage_outbox");
        jdbc.update("DELETE FROM content_reference");
        jdbc.update("DELETE FROM span_record");
        jdbc.update("DELETE FROM trace_record");
        jdbc.update("DELETE FROM request_idempotency");
        jdbc.update("DELETE FROM retention_job");
        jdbc.update("DELETE FROM evaluation_result_summary");
        store = newStore(new LocalFileContentStore(contentRoot));
    }

    @Test
    void firstWritePersistsAndSameCanonicalSpansAreDuplicates() throws Exception {
        TraceWritePort.TraceWriteCommand command = command("project-alpha", canonicalTrace());

        TraceWritePort.TraceWriteResult first = store.write(command);
        TraceWritePort.TraceWriteResult duplicate = store.write(command);

        assertThat(first.spans()).allMatch(span -> span.outcome() == TraceWritePort.Outcome.ACCEPTED);
        assertThat(duplicate.spans()).allMatch(span -> span.outcome() == TraceWritePort.Outcome.DUPLICATE);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM trace_record", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM span_record", Integer.class)).isEqualTo(3);
        assertThat(store.findDigest(
                "project-alpha",
                command.redactedTrace().path("traceId").asText(),
                command.redactedTrace().path("spans").path(0).path("spanId").asText()))
                .hasValueSatisfying(value -> assertThat(value).hasSize(64));
    }

    @Test
    void fiftyConcurrentIdenticalWritesProduceOneAcceptedSpan() throws Exception {
        ObjectNode trace = onlySpan(canonicalTrace(), 0);
        TraceWritePort.TraceWriteCommand command = command("project-alpha", trace);
        CountDownLatch ready = new CountDownLatch(50);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(50);
        try {
            List<Callable<TraceWritePort.Outcome>> calls = new ArrayList<>();
            for (int index = 0; index < 50; index++) {
                calls.add(() -> {
                    ready.countDown();
                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                    return store.write(command).spans().getFirst().outcome();
                });
            }
            List<Future<TraceWritePort.Outcome>> futures = calls.stream()
                    .map(executor::submit)
                    .toList();
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<TraceWritePort.Outcome> outcomes = new ArrayList<>();
            for (Future<TraceWritePort.Outcome> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            assertThat(outcomes).filteredOn(TraceWritePort.Outcome.ACCEPTED::equals).hasSize(1);
            assertThat(outcomes).filteredOn(TraceWritePort.Outcome.DUPLICATE::equals).hasSize(49);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM span_record", Integer.class)).isEqualTo(1);
        }
        finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void changedCanonicalSpanIsConflictAndFirstValueRemainsImmutable() throws Exception {
        ObjectNode original = onlySpan(canonicalTrace(), 0);
        store.write(command("project-alpha", original));
        ObjectNode changed = original.deepCopy();
        ((ObjectNode) changed.path("spans").path(0)).put("name", "changed-name");

        TraceWritePort.SpanWriteResult result = store.write(
                command("project-alpha", changed)).spans().getFirst();

        assertThat(result.outcome()).isEqualTo(TraceWritePort.Outcome.SPAN_CONFLICT);
        assertThat(result.code()).isEqualTo("SPAN_CONFLICT");
        assertThat(jdbc.queryForObject(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(span_json, '$.name')) FROM span_record",
                String.class)).isEqualTo("invoke_agent checkout-assistant");
    }

    @Test
    void childBeforeParentAndLateSpanAreAcceptedWhileCompletionIsMonotonic() throws Exception {
        ObjectNode source = canonicalTrace();
        ObjectNode childFirst = onlySpan(source, 1);
        childFirst.put("completion", "IN_PROGRESS");
        childFirst.remove("endedAt");
        store.write(command("project-alpha", childFirst));

        ObjectNode parentComplete = onlySpan(source, 0);
        store.write(command("project-alpha", parentComplete));

        ObjectNode late = onlySpan(source, 2);
        late.put("completion", "IN_PROGRESS");
        store.write(command("project-alpha", late));

        assertThat(jdbc.queryForObject("SELECT completion FROM trace_record", String.class))
                .isEqualTo("COMPLETE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM span_record", Integer.class)).isEqualTo(3);
    }

    @Test
    void identicalExternalIdsRemainIsolatedByProject() throws Exception {
        TraceWritePort.TraceWriteCommand alpha = command("project-alpha", onlySpan(canonicalTrace(), 0));
        TraceWritePort.TraceWriteCommand beta = command("project-beta", onlySpan(canonicalTrace(), 0));

        assertThat(store.write(alpha).spans().getFirst().outcome())
                .isEqualTo(TraceWritePort.Outcome.ACCEPTED);
        assertThat(store.write(beta).spans().getFirst().outcome())
                .isEqualTo(TraceWritePort.Outcome.ACCEPTED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM trace_record", Integer.class)).isEqualTo(2);
        assertThat(store.findDigest("project-missing",
                alpha.redactedTrace().path("traceId").asText(),
                alpha.redactedTrace().path("spans").path(0).path("spanId").asText())).isEmpty();
    }

    @Test
    void databaseFailureDiscardsAllStagedContentAndRollsBackReferences() throws Exception {
        RecordingContentStore content = new RecordingContentStore(true, false);
        JdbcTraceStore failingStore = newStore(content);
        ObjectNode trace = onlySpan(canonicalTrace(), 0);
        ObjectNode span = (ObjectNode) trace.path("spans").path(0);
        span.set("input", captured("input"));
        span.set("output", captured("output"));

        assertThatThrownBy(() -> failingStore.write(command("project-alpha", trace)))
                .isInstanceOf(RuntimeException.class);
        assertThat(content.discarded).hasSize(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM span_record", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM content_reference", Integer.class)).isZero();
    }

    @Test
    void finalizeFailureLeavesDurableRetryableOutboxWithoutLosingAcceptedSpan() throws Exception {
        RecordingContentStore content = new RecordingContentStore(false, true);
        JdbcTraceStore retryingStore = newStore(content);
        ObjectNode trace = onlySpan(canonicalTrace(), 0);
        ((ObjectNode) trace.path("spans").path(0)).set("input", captured("input"));

        TraceWritePort.TraceWriteResult result = retryingStore.write(command("project-alpha", trace));

        assertThat(result.spans().getFirst().outcome()).isEqualTo(TraceWritePort.Outcome.ACCEPTED);
        assertThat(jdbc.queryForObject("SELECT status FROM content_reference", String.class))
                .isEqualTo("STAGED");
        assertThat(jdbc.queryForObject("SELECT attempts FROM storage_outbox", Integer.class)).isEqualTo(1);
    }

    @Test
    void projectTimeQueryAdvertisesTheCompositeIndex() throws Exception {
        store.write(command("project-alpha", onlySpan(canonicalTrace(), 0)));
        String possibleKeys = jdbc.queryForObject(
                "EXPLAIN SELECT external_trace_id FROM trace_record "
                        + "WHERE project_id = ? AND started_at >= ? ORDER BY started_at DESC LIMIT 100",
                (result, row) -> result.getString("possible_keys"),
                "project-alpha",
                java.time.LocalDateTime.parse("2026-07-01T00:00:00"));
        assertThat(possibleKeys).contains("idx_trace_project_started");
    }

    @Test
    void requestReservationReplaysCompletedResponseConflictsAndRecoversExpiredLease() {
        JdbcRequestIdempotencyStore idempotency = new JdbcRequestIdempotencyStore(
                jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                CLOCK);
        String key = "019f80b0-5d94-7c70-bb18-01cc624eae11";
        String digest = "1".repeat(64);
        IdempotencyPort.Reserved reserved = (IdempotencyPort.Reserved) idempotency.reserve(
                "project-alpha", key, digest, Duration.ofHours(24), Duration.ofSeconds(30));
        IdempotencyPort.StoredResponse response = new IdempotencyPort.StoredResponse(
                202, "application/json", "request-1", "accepted".getBytes());
        idempotency.complete(reserved.reservationId(), response);

        assertThat(idempotency.reserve(
                "project-alpha", key, digest, Duration.ofHours(24), Duration.ofSeconds(30)))
                .isInstanceOfSatisfying(IdempotencyPort.Replay.class,
                        replay -> assertThat(replay.response().body()).isEqualTo(response.body()));
        assertThat(idempotency.reserve(
                "project-alpha", key, "2".repeat(64),
                Duration.ofHours(24), Duration.ofSeconds(30)))
                .isInstanceOf(IdempotencyPort.Conflict.class);

        String recoveryKey = "019f80b0-5d94-7c70-bb18-01cc624eae12";
        idempotency.reserve("project-alpha", recoveryKey, digest,
                Duration.ofHours(24), Duration.ofSeconds(1));
        JdbcRequestIdempotencyStore afterLease = new JdbcRequestIdempotencyStore(
                jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                Clock.offset(CLOCK, Duration.ofSeconds(2)));
        assertThat(afterLease.reserve("project-alpha", recoveryKey, digest,
                Duration.ofHours(24), Duration.ofSeconds(30)))
                .isInstanceOf(IdempotencyPort.Reserved.class);
    }

    @Test
    void retentionIsBoundedRetriesObjectFailureAndPreservesEvaluationSummary() throws Exception {
        RecordingContentStore content = new RecordingContentStore(false, false);
        content.failDelete = true;
        JdbcTraceStore traceStore = newStore(content);
        ObjectNode trace = onlySpan(canonicalTrace(), 0);
        ((ObjectNode) trace.path("spans").path(0)).set("input", captured("input"));
        traceStore.write(command("project-alpha", trace));
        jdbc.update("INSERT INTO evaluation_result_summary (internal_id, project_id, external_trace_id, "
                        + "evaluator_id, summary_json, evaluated_at) VALUES (UUID_TO_BIN(UUID()), ?, UNHEX(?), "
                        + "'quality', '{\"score\":1}', ?)",
                "project-alpha", trace.path("traceId").asText(),
                java.time.LocalDateTime.parse("2026-07-22T03:00:00"));

        JdbcTraceRetentionService retention = new JdbcTraceRetentionService(
                jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                content,
                CLOCK);
        JdbcTraceRetentionService.BatchResult result = retention.deleteExpiredTraces(
                "project-alpha", Instant.parse("2026-08-01T00:00:00Z"), 1);

        assertThat(result.retryScheduled()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM trace_record", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM evaluation_result_summary", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM content_reference", String.class))
                .isEqualTo("DELETE_PENDING");
    }

    @Test
    void retentionJobsAreClaimedWithDatabaseLeases() {
        jdbc.update("INSERT INTO retention_job (internal_id, job_type, project_id, status, "
                        + "next_attempt_at, created_at, updated_at) VALUES (UUID_TO_BIN(UUID()), "
                        + "'TRACE_DELETE', 'project-alpha', 'PENDING', ?, ?, ?)",
                java.time.LocalDateTime.parse("2026-07-22T02:00:00"),
                java.time.LocalDateTime.parse("2026-07-22T02:00:00"),
                java.time.LocalDateTime.parse("2026-07-22T02:00:00"));
        JdbcRetentionJobStore jobs = new JdbcRetentionJobStore(
                jdbc, new TransactionTemplate(new DataSourceTransactionManager(dataSource)));

        RetentionPort.ClaimedJob claimed = jobs.claim(
                "worker-1", CLOCK.instant(), Duration.ofSeconds(30)).orElseThrow();
        jobs.complete(claimed.jobId(), "cursor-1", CLOCK.instant());

        assertThat(jdbc.queryForObject("SELECT status FROM retention_job", String.class))
                .isEqualTo("COMPLETED");
    }

    private JdbcTraceStore newStore(ContentStore contentStore) {
        return new JdbcTraceStore(
                jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                JSON,
                contentStore,
                CLOCK);
    }

    private static TraceWritePort.TraceWriteCommand command(String projectId, ObjectNode trace)
            throws Exception {
        JsonNode batch = fixture();
        return new TraceWritePort.TraceWriteCommand(
                projectId,
                batch.path("source"),
                batch.path("resource"),
                trace,
                "sha-256:v1",
                "0".repeat(64));
    }

    private static ObjectNode canonicalTrace() throws Exception {
        return fixture().path("traces").path(0).deepCopy();
    }

    private static JsonNode fixture() throws IOException {
        try (InputStream input = MysqlTraceStorageIntegrationTest.class.getClassLoader()
                .getResourceAsStream("contracts/001/examples/valid-trace-batch.json")) {
            if (input == null) {
                throw new IllegalStateException("missing canonical fixture");
            }
            return JSON.readTree(input);
        }
    }

    private static ObjectNode onlySpan(ObjectNode source, int index) {
        ObjectNode trace = source.deepCopy();
        JsonNode selected = trace.path("spans").path(index).deepCopy();
        ArrayNode spans = JSON.createArrayNode();
        spans.add(selected);
        trace.set("spans", spans);
        return trace;
    }

    private static ObjectNode captured(String value) {
        ObjectNode content = JSON.createObjectNode();
        content.put("state", "CAPTURED");
        content.put("mediaType", "text/plain");
        content.put("value", value);
        return content;
    }

    private static final class RecordingContentStore implements ContentStore {
        private final boolean duplicateReferences;
        private final boolean failFinalize;
        private final AtomicInteger sequence = new AtomicInteger();
        private final List<StagedContent> discarded = new ArrayList<>();
        private boolean failDelete;

        private RecordingContentStore(boolean duplicateReferences, boolean failFinalize) {
            this.duplicateReferences = duplicateReferences;
            this.failFinalize = failFinalize;
        }

        @Override
        public StagedContent stage(String projectId, ContentPayload payload) {
            int number = sequence.incrementAndGet();
            String reference = duplicateReferences ? "a".repeat(32) : String.format("%032x", number);
            return new StagedContent(new ContentReference(reference), String.format("%032x", number + 100));
        }

        @Override
        public void finalizeContent(StagedContent staged) {
            if (failFinalize) {
                throw new IllegalStateException("simulated object-store outage");
            }
        }

        @Override
        public void discard(StagedContent staged) {
            discarded.add(staged);
        }

        @Override
        public void delete(ContentReference reference) {
            if (failDelete) {
                throw new IllegalStateException("simulated object delete failure");
            }
        }

        @Override
        public Optional<ContentObject> read(ContentReference reference) {
            return Optional.empty();
        }
    }
}
