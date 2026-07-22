package io.springagentops.ingestion;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class TraceIngestionHttpTest {

    private static final String API_KEY = "test-api-key-0000000000000001";
    private static final String IDEMPOTENCY_KEY = "019f80b0-5d94-7c70-bb18-01cc624eae11";
    private static final String PROJECT_ID = "project-alpha";
    private final ObjectMapper json = new ObjectMapper();

    private RecordingRedaction redaction;
    private RecordingWrite write;
    private RecordingEvents events;
    private TestIdempotency idempotency;
    private TestRateLimit rateLimit;
    private TestAuthenticator authenticator;
    private SimpleMeterRegistry meters;
    private MockMvc http;

    @BeforeEach
    void setUp() {
        redaction = new RecordingRedaction();
        write = new RecordingWrite();
        events = new RecordingEvents();
        idempotency = new TestIdempotency();
        rateLimit = new TestRateLimit();
        authenticator = new TestAuthenticator();
        meters = new SimpleMeterRegistry();
        rebuildHttp(IngestionProperties.defaults());
    }

    private void rebuildHttp(IngestionProperties properties) {
        http = standaloneSetup(new TraceIngestionController(
                authenticator,
                rateLimit,
                idempotency,
                redaction,
                write,
                events,
                meters,
                properties,
                json))
                .build();
    }

    @Test
    void canonical001FixtureIsRedactedWrittenAndAccepted() throws Exception {
        http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isAccepted())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.schemaVersion").value("1.0.0"))
                .andExpect(jsonPath("$.summary.acceptedTraces").value(1))
                .andExpect(jsonPath("$.summary.acceptedSpans").value(3))
                .andExpect(jsonPath("$.summary.rejectedTraces").value(0))
                .andExpect(jsonPath("$.traces[0].traceId").value(
                        "4bf92f3577b34da6a3ce929d0e0e4736"))
                .andExpect(jsonPath("$.traces[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$.traces[0].spans[2].status").value("ACCEPTED"));

        assertThat(redaction.calls).hasSize(1);
        assertThat(write.commands).hasSize(1);
        assertThat(write.commands.getFirst().projectId()).isEqualTo(PROJECT_ID);
        assertThat(write.commands.getFirst().digestAlgorithm()).isEqualTo("sha-256:v1");
        assertThat(redaction.sequence).containsExactly("redact", "write", "event");
        assertThat(events.accepted).hasSize(1);
    }

    @Test
    void malformedJsonAndInvalidBatchEnvelopeReturn400WithoutItemCommit() throws Exception {
        http.perform(validRequest("{".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_JSON"));

        ObjectNode unsupportedVersion = (ObjectNode) readFixture();
        unsupportedVersion.put("schemaVersion", "2.0.0");
        http.perform(validRequest(json.writeValueAsBytes(unsupportedVersion)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BATCH"))
                .andExpect(jsonPath("$.errors[0].path").value("/schemaVersion"));

        ObjectNode smuggledProject = (ObjectNode) readFixture();
        smuggledProject.put("projectId", "project-beta");
        http.perform(validRequest(json.writeValueAsBytes(smuggledProject)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BATCH"));

        assertThat(write.commands).isEmpty();
        assertThat(redaction.calls).isEmpty();
        assertThat(idempotency.reservations).isEmpty();
    }

    @Test
    void unsupportedContentTypeAndEncodingReturn415() throws Exception {
        http.perform(post(TraceIngestionController.PATH)
                        .header("X-SpringAgentOps-Api-Key", API_KEY)
                        .header("Idempotency-Key", IDEMPOTENCY_KEY)
                        .contentType(MediaType.TEXT_PLAIN)
                        .content(canonicalFixture()))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        http.perform(validRequest(canonicalFixture()).header("Content-Encoding", "br"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_CONTENT_ENCODING"));

        http.perform(validRequest(canonicalFixture()).header("Content-Encoding", "identity"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_CONTENT_ENCODING"));

        assertThat(write.commands).isEmpty();
    }

    @Test
    void invalidTraceIsRejectedWithoutRollingBackTheValidTrace() throws Exception {
        ObjectNode batch = (ObjectNode) readFixture();
        ObjectNode invalidTrace = batch.path("traces").path(0).deepCopy();
        invalidTrace.put("traceId", "5bf92f3577b34da6a3ce929d0e0e4736");
        invalidTrace.put("completion", "IN_PROGRESS");
        invalidTrace.remove("rootSpanId");
        ArrayNode invalidSpans = json.createArrayNode();
        ObjectNode invalidSpan = invalidTrace.path("spans").path(0).deepCopy();
        invalidSpan.put("spanId", "xyz");
        invalidSpans.add(invalidSpan);
        invalidTrace.set("spans", invalidSpans);
        ((ArrayNode) batch.path("traces")).add(invalidTrace);

        http.perform(validRequest(json.writeValueAsBytes(batch)))
                .andExpect(status().isMultiStatus())
                .andExpect(jsonPath("$.summary.acceptedTraces").value(1))
                .andExpect(jsonPath("$.summary.rejectedTraces").value(1))
                .andExpect(jsonPath("$.summary.acceptedSpans").value(3))
                .andExpect(jsonPath("$.summary.rejectedSpans").value(1))
                .andExpect(jsonPath("$.traces[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$.traces[1].status").value("REJECTED"))
                .andExpect(jsonPath("$.traces[1].spans[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.traces[1].spans[0].errors[0].path")
                        .value("/traces/1/spans/0/spanId"));

        assertThat(write.commands).hasSize(1);
        assertThat(events.accepted).hasSize(1);
    }

    @Test
    void sameKeyAndPayloadReplaysTheExactCompletedResponseWithoutWritingAgain()
            throws Exception {
        MvcResult first = http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isAccepted())
                .andReturn();
        MvcResult replay = http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isAccepted())
                .andReturn();

        assertThat(replay.getResponse().getContentAsByteArray())
                .isEqualTo(first.getResponse().getContentAsByteArray());
        assertThat(replay.getResponse().getHeader("X-Request-Id"))
                .isEqualTo(first.getResponse().getHeader("X-Request-Id"));
        assertThat(write.commands).hasSize(1);
        assertThat(events.accepted).hasSize(1);
    }

    @Test
    void concurrentSameKeyAndPayloadWaitsForAndReplaysTheFirstResponse()
            throws Exception {
        write.blockUntilReleased = true;
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> first = executor.submit(() ->
                    http.perform(validRequest(canonicalFixture())).andReturn());
            assertThat(write.entered.await(2, TimeUnit.SECONDS)).isTrue();
            Future<MvcResult> concurrent = executor.submit(() ->
                    http.perform(validRequest(canonicalFixture())).andReturn());
            assertThat(idempotency.pendingObserved.await(2, TimeUnit.SECONDS)).isTrue();

            write.release.countDown();
            MvcResult firstResult = first.get(2, TimeUnit.SECONDS);
            MvcResult concurrentResult = concurrent.get(2, TimeUnit.SECONDS);

            assertThat(firstResult.getResponse().getStatus()).isEqualTo(202);
            assertThat(concurrentResult.getResponse().getStatus()).isEqualTo(202);
            assertThat(concurrentResult.getResponse().getContentAsByteArray())
                    .isEqualTo(firstResult.getResponse().getContentAsByteArray());
            assertThat(write.commands).hasSize(1);
        }
        finally {
            write.release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void sameKeyWithDifferentPayloadReturns409WithoutAnotherWrite() throws Exception {
        http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isAccepted());
        ObjectNode changed = (ObjectNode) readFixture();
        changed.put("sentAt", "2026-07-20T10:00:02.250Z");

        http.perform(validRequest(json.writeValueAsBytes(changed)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        assertThat(write.commands).hasSize(1);
    }

    @Test
    void canonicalDigestIgnoresJsonObjectFieldOrdering() throws Exception {
        String key = "019f80b0-5d94-7c70-bb18-01cc624eae23";
        ObjectNode original = (ObjectNode) readFixture();
        ObjectNode reordered = json.createObjectNode();
        reordered.set("traces", original.path("traces"));
        reordered.set("resource", original.path("resource"));
        reordered.set("source", original.path("source"));
        reordered.set("sentAt", original.path("sentAt"));
        reordered.set("schemaVersion", original.path("schemaVersion"));

        http.perform(validRequest(json.writeValueAsBytes(original), key))
                .andExpect(status().isAccepted());
        http.perform(validRequest(json.writeValueAsBytes(reordered), key))
                .andExpect(status().isAccepted());

        ObjectNode equivalentTimezone = original.deepCopy();
        equivalentTimezone.put("sentAt", "2026-07-20T12:00:01.250+02:00");
        http.perform(validRequest(json.writeValueAsBytes(equivalentTimezone), key))
                .andExpect(status().isAccepted());

        assertThat(write.commands).hasSize(1);
    }

    @Test
    void writePortDuplicateAndConflictOutcomesMapTo202And207() throws Exception {
        write.forcedOutcome = TraceWritePort.Outcome.DUPLICATE;
        http.perform(validRequest(canonicalFixture(),
                        "019f80b0-5d94-7c70-bb18-01cc624eae21"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.summary.duplicateTraces").value(1))
                .andExpect(jsonPath("$.summary.duplicateSpans").value(3))
                .andExpect(jsonPath("$.traces[0].status").value("DUPLICATE"));

        write.forcedOutcome = TraceWritePort.Outcome.SPAN_CONFLICT;
        http.perform(validRequest(canonicalFixture(),
                        "019f80b0-5d94-7c70-bb18-01cc624eae22"))
                .andExpect(status().isMultiStatus())
                .andExpect(jsonPath("$.summary.rejectedSpans").value(3))
                .andExpect(jsonPath("$.traces[0].spans[0].errors[0].code")
                        .value("SPAN_CONFLICT"));
    }

    @Test
    void secretCanaryIsReplacedBeforeWriteAndNeverAppearsInEventOrResponse()
            throws Exception {
        String secret = "secret-canary-never-cross-redaction-boundary";
        ObjectNode batch = (ObjectNode) readFixture();
        ObjectNode input = json.createObjectNode();
        input.put("state", "CAPTURED");
        input.put("mediaType", "text/plain");
        input.put("value", secret);
        ((ObjectNode) batch.at("/traces/0/spans/0")).set("input", input);
        redaction.secretToReplace = secret;

        MvcResult result = http.perform(validRequest(json.writeValueAsBytes(batch)))
                .andExpect(status().isAccepted())
                .andReturn();

        assertThat(write.commands).hasSize(1);
        assertThat(write.commands.getFirst().redactedTrace().toString())
                .doesNotContain(secret)
                .contains("[REDACTED]");
        assertThat(events.accepted.toString()).doesNotContain(secret);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(secret);
    }

    @Test
    void validGzipPayloadIsAccepted() throws Exception {
        http.perform(validRequest(gzip(canonicalFixture()))
                        .header("Content-Encoding", "gzip"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.summary.acceptedTraces").value(1));

        assertThat(write.commands).hasSize(1);
    }

    @Test
    void compressedAndDecompressedLimitsReturn413BeforeReservation() throws Exception {
        byte[] compressed = gzip(canonicalFixture());
        rebuildHttp(new IngestionProperties(
                compressed.length - 1,
                20_000,
                64,
                250_000,
                Duration.ofHours(24),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5)));
        http.perform(validRequest(compressed).header("Content-Encoding", "gzip"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("COMPRESSED_PAYLOAD_TOO_LARGE"));

        idempotency = new TestIdempotency();
        rebuildHttp(new IngestionProperties(
                compressed.length + 1,
                canonicalFixture().length - 1,
                64,
                250_000,
                Duration.ofHours(24),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5)));
        http.perform(validRequest(compressed).header("Content-Encoding", "gzip"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("DECOMPRESSED_PAYLOAD_TOO_LARGE"));

        assertThat(write.commands).isEmpty();
        assertThat(idempotency.reservations).isEmpty();
    }

    @Test
    void excessiveJsonDepthAndTokenCountReturn413BeforeParsingTheTree()
            throws Exception {
        ObjectNode deepBatch = (ObjectNode) readFixture();
        ObjectNode content = json.createObjectNode();
        content.put("state", "CAPTURED");
        ObjectNode root = json.createObjectNode();
        ObjectNode cursor = root;
        for (int level = 0; level < 20; level++) {
            ObjectNode next = json.createObjectNode();
            cursor.set("nested", next);
            cursor = next;
        }
        content.set("value", root);
        ((ObjectNode) deepBatch.at("/traces/0/spans/0")).set("input", content);
        rebuildHttp(new IngestionProperties(
                2 * 1024 * 1024,
                10 * 1024 * 1024,
                12,
                250_000,
                Duration.ofHours(24),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5)));
        http.perform(validRequest(json.writeValueAsBytes(deepBatch)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("JSON_LIMIT_EXCEEDED"));

        idempotency = new TestIdempotency();
        rebuildHttp(new IngestionProperties(
                2 * 1024 * 1024,
                10 * 1024 * 1024,
                64,
                20,
                Duration.ofHours(24),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5)));
        http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("JSON_LIMIT_EXCEEDED"));

        assertThat(write.commands).isEmpty();
        assertThat(idempotency.reservations).isEmpty();
    }

    @Test
    void projectRateLimitReturns429WithRetryAfterAndNoReservation() throws Exception {
        rateLimit.decision = RateLimitPort.Decision.rejected(17);

        http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "17"))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));

        assertThat(idempotency.reservations).isEmpty();
        assertThat(write.commands).isEmpty();
    }

    @Test
    void unavailableRedactionPolicyReturnsRetryable503AndAbandonsReservation()
            throws Exception {
        redaction.forcedResult = new RedactionPolicyPort.Unavailable();

        http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("REDACTION_POLICY_UNAVAILABLE"));

        assertThat(write.commands).isEmpty();
        assertThat(idempotency.reservations).isEmpty();
    }

    @Test
    void unexpectedWriteFailureReturnsSafe500AndAllowsUnchangedRetry() throws Exception {
        String secret = "secret-from-internal-stack-canary";
        write.failure = new IllegalStateException(secret);

        MvcResult failed = http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();
        assertThat(failed.getResponse().getContentAsString()).doesNotContain(secret);
        assertThat(idempotency.reservations).isEmpty();
        assertThat(events.accepted).isEmpty();

        write.failure = null;
        http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isAccepted());
    }

    @Test
    void metricsUseOnlyBoundedStatusAndCodeTags() throws Exception {
        http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isAccepted());

        assertThat(meters.getMeters()).isNotEmpty();
        assertThat(meters.getMeters())
                .allSatisfy(meter -> {
                    assertThat(meter.getId().getTags())
                            .allSatisfy(tag -> assertThat(tag.getKey())
                                    .isIn("status", "code"));
                    assertThat(meter.getId().toString())
                            .doesNotContain(PROJECT_ID)
                            .doesNotContain("4bf92f3577b34da6a3ce929d0e0e4736");
                });
    }

    @Test
    void authenticationAndAdmissionFailuresReturnSafe500WithoutReadingItems()
            throws Exception {
        String secret = "auth-internal-secret-canary";
        authenticator.failure = new IllegalStateException(secret);
        MvcResult authFailure = http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();
        assertThat(authFailure.getResponse().getContentAsString()).doesNotContain(secret);
        assertThat(idempotency.reservations).isEmpty();

        authenticator.failure = null;
        rateLimit.failure = new IllegalStateException(secret);
        MvcResult rateFailure = http.perform(validRequest(canonicalFixture()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();
        assertThat(rateFailure.getResponse().getContentAsString()).doesNotContain(secret);
        assertThat(idempotency.reservations).isEmpty();
    }

    private MockHttpServletRequestBuilder validRequest(byte[] body) {
        return validRequest(body, IDEMPOTENCY_KEY);
    }

    private MockHttpServletRequestBuilder validRequest(byte[] body, String idempotencyKey) {
        return post(TraceIngestionController.PATH)
                .header("X-SpringAgentOps-Api-Key", API_KEY)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private byte[] canonicalFixture() throws IOException {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(
                "contracts/001/examples/valid-trace-batch.json")) {
            if (input == null) {
                throw new IllegalStateException("missing canonical fixture");
            }
            return input.readAllBytes();
        }
    }

    private JsonNode readFixture() throws IOException {
        return json.readTree(canonicalFixture());
    }

    private static byte[] gzip(byte[] value) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            gzip.write(value);
        }
        return output.toByteArray();
    }

    private final class RecordingRedaction implements RedactionPolicyPort {
        private final List<JsonNode> calls = new ArrayList<>();
        private final List<String> sequence = new ArrayList<>();
        private String secretToReplace;
        private Result forcedResult;

        @Override
        public Result redact(String projectId, JsonNode normalizedTrace) {
            calls.add(normalizedTrace.deepCopy());
            sequence.add("redact");
            if (forcedResult != null) {
                return forcedResult;
            }
            JsonNode redacted = normalizedTrace.deepCopy();
            if (secretToReplace != null) {
                replaceText(redacted, secretToReplace);
            }
            return new Redacted(redacted);
        }

        private void replaceText(JsonNode node, String secret) {
            if (node.isObject()) {
                node.properties().forEach(entry -> {
                    if (entry.getValue().isTextual()
                            && entry.getValue().asText().contains(secret)) {
                        ((ObjectNode) node).put(
                                entry.getKey(), entry.getValue().asText().replace(
                                        secret, "[REDACTED]"));
                    }
                    else {
                        replaceText(entry.getValue(), secret);
                    }
                });
            }
            else if (node.isArray()) {
                node.forEach(child -> replaceText(child, secret));
            }
        }
    }

    private final class RecordingWrite implements TraceWritePort {
        private final List<TraceWriteCommand> commands = new ArrayList<>();
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private boolean blockUntilReleased;
        private Outcome forcedOutcome = Outcome.ACCEPTED;
        private RuntimeException failure;

        @Override
        public TraceWriteResult write(TraceWriteCommand command) {
            commands.add(command);
            redaction.sequence.add("write");
            if (failure != null) {
                throw failure;
            }
            entered.countDown();
            if (blockUntilReleased) {
                try {
                    if (!release.await(2, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test write was not released");
                    }
                }
                catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("test write interrupted", exception);
                }
            }
            List<SpanWriteResult> spans = new ArrayList<>();
            for (JsonNode span : command.redactedTrace().path("spans")) {
                spans.add(new SpanWriteResult(
                        span.path("spanId").asText(),
                        forcedOutcome,
                        forcedOutcome == Outcome.SPAN_CONFLICT ? "SPAN_CONFLICT" : null));
            }
            return new TraceWriteResult(spans);
        }
    }

    private final class RecordingEvents implements IngestionEventPort {
        private final List<TraceAccepted> accepted = new ArrayList<>();

        @Override
        public void traceAccepted(TraceAccepted event) {
            accepted.add(event);
            redaction.sequence.add("event");
        }
    }

    private static final class TestIdempotency implements IdempotencyPort {
        private final Map<String, Entry> reservations = new LinkedHashMap<>();
        private final CountDownLatch pendingObserved = new CountDownLatch(1);

        @Override
        public synchronized Reservation reserve(
                String projectId,
                String key,
                String digest,
                Duration retention,
                Duration lease) {
            String scopedKey = projectId + ":" + key;
            Entry existing = reservations.get(scopedKey);
            if (existing == null) {
                Entry created = new Entry(digest);
                reservations.put(scopedKey, created);
                return new Reserved(scopedKey);
            }
            if (!existing.digest.equals(digest)) {
                return new Conflict();
            }
            if (existing.response.isDone()) {
                return new Replay(existing.response.join());
            }
            pendingObserved.countDown();
            return new Pending(existing.response);
        }

        @Override
        public synchronized void complete(String reservationId, StoredResponse response) {
            reservations.get(reservationId).response.complete(response);
        }

        @Override
        public synchronized void abandon(String reservationId) {
            Entry entry = reservations.remove(reservationId);
            if (entry != null) {
                entry.response.completeExceptionally(
                        new IllegalStateException("reservation abandoned"));
            }
        }

        private static final class Entry {
            private final String digest;
            private final CompletableFuture<StoredResponse> response = new CompletableFuture<>();

            private Entry(String digest) {
                this.digest = digest;
            }
        }
    }

    private static final class TestRateLimit implements RateLimitPort {
        private Decision decision = Decision.allowed();
        private RuntimeException failure;

        @Override
        public Decision check(ProjectKeyAuthenticator.AuthenticatedProject project) {
            if (failure != null) {
                throw failure;
            }
            return decision;
        }
    }

    private static final class TestAuthenticator implements ProjectKeyAuthenticator {
        private RuntimeException failure;

        @Override
        public Optional<AuthenticatedProject> authenticate(String rawApiKey) {
            if (failure != null) {
                throw failure;
            }
            return Optional.of(new AuthenticatedProject(PROJECT_ID));
        }
    }
}
