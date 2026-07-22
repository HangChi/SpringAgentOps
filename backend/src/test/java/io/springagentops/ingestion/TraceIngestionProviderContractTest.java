package io.springagentops.ingestion;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class TraceIngestionProviderContractTest {

    private static final String API_KEY = "provider-contract-key-0000001";
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicInteger keys = new AtomicInteger();
    private JsonNode fixture;
    private JsonNode vectors;
    private MockMvc http;

    @BeforeEach
    void setUp() throws IOException {
        fixture = resource("contracts/001/examples/valid-trace-batch.json");
        vectors = resource("contracts/001/test-vectors.json");
        http = standaloneSetup(new TraceIngestionController(
                key -> Optional.of(new ProjectKeyAuthenticator.AuthenticatedProject("project")),
                project -> RateLimitPort.Decision.allowed(),
                new AlwaysNewIdempotency(),
                (project, trace) -> new RedactionPolicyPort.Redacted(trace),
                command -> {
                    List<TraceWritePort.SpanWriteResult> spans = new ArrayList<>();
                    command.redactedTrace().path("spans").forEach(span -> spans.add(
                            new TraceWritePort.SpanWriteResult(
                                    span.path("spanId").asText(),
                                    TraceWritePort.Outcome.ACCEPTED,
                                    null)));
                    return new TraceWritePort.TraceWriteResult(spans);
                },
                event -> { },
                new SimpleMeterRegistry(),
                IngestionProperties.defaults(),
                json)).build();
    }

    @TestFactory
    Stream<DynamicTest> acceptsEvery001PositiveVector() {
        return cases("positiveCases").map(testCase -> dynamicTest(
                testCase.path("name").asText(), () ->
                        assertThat(post(payloadFor(testCase)).getResponse().getStatus())
                                .isEqualTo(202)));
    }

    @TestFactory
    Stream<DynamicTest> rejectsEvery001SchemaVectorAtItsApprovedPath() {
        return cases("schemaCases").map(testCase -> dynamicTest(
                testCase.path("name").asText(), () -> {
                    MvcResult result = post(payloadFor(testCase));
                    String expectedPath = testCase.path("expectedPath").asText();
                    int expectedStatus = expectedPath.equals("/sentAt")
                            || expectedPath.equals("/traces") ? 400 : 207;
                    assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
                    assertThat(result.getResponse().getContentAsString())
                            .contains(expectedPath);
                }));
    }

    @TestFactory
    Stream<DynamicTest> rejectsEvery001SemanticVectorWithItsApprovedCodeAndPath() {
        return cases("semanticCases").map(testCase -> dynamicTest(
                testCase.path("name").asText(), () -> {
                    MvcResult result = post(payloadFor(testCase));
                    String code = testCase.path("expectedCode").asText();
                    int expectedStatus = code.startsWith("BATCH_")
                            || code.equals("SENSITIVE_RESOURCE_ATTRIBUTE") ? 400 : 207;
                    assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
                    assertThat(result.getResponse().getContentAsString())
                            .contains(code)
                            .contains(testCase.path("expectedPath").asText());
                }));
    }

    private Stream<JsonNode> cases(String field) {
        List<JsonNode> result = new ArrayList<>();
        vectors.path(field).forEach(result::add);
        return result.stream();
    }

    private JsonNode payloadFor(JsonNode testCase) {
        ObjectNode payload = fixture.deepCopy();
        if (testCase.hasNonNull("builder")) {
            applyBuilder(payload, testCase.path("builder").asText());
        }
        testCase.path("mutations").forEach(mutation -> applyMutation(payload, mutation));
        return payload;
    }

    private void applyMutation(ObjectNode payload, JsonNode mutation) {
        String operation = mutation.path("op").asText();
        String path = mutation.path("path").asText();
        if (operation.equals("generatedContent")) {
            ObjectNode content = (ObjectNode) payload.at(path);
            content.put("state", "CAPTURED");
            content.put("mediaType", "text/plain");
            content.put("value", "x".repeat(mutation.path("length").asInt()));
            return;
        }
        JsonPointer pointer = JsonPointer.compile(path);
        JsonNode parent = payload.at(pointer.head());
        JsonPointer leaf = pointer.last();
        if (parent.isObject()) {
            ObjectNode object = (ObjectNode) parent;
            if (operation.equals("remove")) {
                object.remove(leaf.getMatchingProperty());
            }
            else {
                object.set(leaf.getMatchingProperty(), mutation.path("value").deepCopy());
            }
        }
        else if (parent.isArray()) {
            ArrayNode array = (ArrayNode) parent;
            if (operation.equals("remove")) {
                array.remove(leaf.getMatchingIndex());
            }
            else {
                array.set(leaf.getMatchingIndex(), mutation.path("value").deepCopy());
            }
        }
    }

    private void applyBuilder(ObjectNode payload, String builder) {
        switch (builder) {
            case "traceCountOverLimit" -> traceCountOverLimit(payload);
            case "attributeCountOverLimit" -> attributeCountOverLimit(payload);
            case "batchSpanCountOverLimit" -> batchSpanCountOverLimit(payload);
            case "batchContentOverLimit" -> batchContentOverLimit(payload);
            default -> throw new IllegalArgumentException("Unknown vector builder: " + builder);
        }
    }

    private void traceCountOverLimit(ObjectNode payload) {
        ObjectNode template = payload.path("traces").path(0).deepCopy();
        ArrayNode traces = json.createArrayNode();
        for (int index = 1; index <= 101; index++) {
            ObjectNode trace = template.deepCopy();
            trace.put("traceId", "%032x".formatted(index));
            traces.add(trace);
        }
        payload.set("traces", traces);
    }

    private void attributeCountOverLimit(ObjectNode payload) {
        ObjectNode attributes = json.createObjectNode();
        for (int index = 0; index < 129; index++) {
            attributes.put("vendor.attribute." + index, index);
        }
        ((ObjectNode) payload.at("/traces/0/spans/0")).set("attributes", attributes);
    }

    private void batchSpanCountOverLimit(ObjectNode payload) {
        ObjectNode traceTemplate = payload.path("traces").path(0).deepCopy();
        ArrayNode traces = json.createArrayNode();
        int sequence = 1;
        for (int traceIndex = 1; traceIndex <= 6; traceIndex++) {
            ObjectNode trace = traceTemplate.deepCopy();
            trace.put("traceId", "%032x".formatted(traceIndex));
            trace.put("completion", "IN_PROGRESS");
            trace.remove("rootSpanId");
            ArrayNode spans = json.createArrayNode();
            for (int spanIndex = 0; spanIndex < 1000; spanIndex++) {
                ObjectNode span = json.createObjectNode();
                span.put("spanId", "%016x".formatted(sequence++));
                span.put("type", "CUSTOM");
                span.put("kind", "INTERNAL");
                span.put("name", "span");
                span.put("startedAt", "2026-07-20T10:00:00Z");
                span.put("endedAt", "2026-07-20T10:00:01Z");
                span.set("status", json.createObjectNode().put("code", "OK"));
                span.set("attributes", json.createObjectNode());
                span.set("events", json.createArrayNode());
                span.set("links", json.createArrayNode());
                spans.add(span);
            }
            trace.set("spans", spans);
            traces.add(trace);
        }
        payload.set("traces", traces);
    }

    private void batchContentOverLimit(ObjectNode payload) {
        ObjectNode trace = (ObjectNode) payload.at("/traces/0");
        ObjectNode spanTemplate = trace.path("spans").path(0).deepCopy();
        ArrayNode spans = json.createArrayNode();
        for (int index = 1; index <= 17; index++) {
            ObjectNode span = spanTemplate.deepCopy();
            span.put("spanId", "%016x".formatted(index));
            span.remove("parentSpanId");
            ObjectNode content = json.createObjectNode();
            content.put("state", "CAPTURED");
            content.put("mediaType", "text/plain");
            content.put("value", "x".repeat(65_534));
            span.set("input", content);
            spans.add(span);
        }
        trace.put("completion", "IN_PROGRESS");
        trace.remove("rootSpanId");
        trace.set("spans", spans);
    }

    private MvcResult post(JsonNode payload) throws Exception {
        String key = "provider-key-%016d".formatted(keys.incrementAndGet());
        return http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post(TraceIngestionController.PATH)
                        .header("X-SpringAgentOps-Api-Key", API_KEY)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(payload)))
                .andReturn();
    }

    private JsonNode resource(String path) throws IOException {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("Missing contract resource: " + path);
            }
            return json.readTree(input);
        }
    }

    private static final class AlwaysNewIdempotency implements IdempotencyPort {
        @Override
        public Reservation reserve(
                String projectId,
                String idempotencyKey,
                String payloadDigest,
                java.time.Duration retention,
                java.time.Duration lease) {
            return new Reserved(idempotencyKey);
        }

        @Override
        public void complete(String reservationId, StoredResponse response) {
        }

        @Override
        public void abandon(String reservationId) {
        }
    }
}
