package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class BuiltInStructuredEvaluatorsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final EvaluatorRegistry registry = BuiltInEvaluators.registry(JSON);

    @Test
    void jsonSchemaDistinguishesValidInstanceMismatchAndInvalidSchema() throws Exception {
        JsonNode schema = JSON.readTree("""
                {"type":"object","required":["name","age"],"properties":{
                  "name":{"type":"string"},"age":{"type":"integer","minimum":18}}}
                """);
        EvaluatorDefinition definition = definition("schema", "JSON_SCHEMA",
                JSON.createObjectNode().set("schema", schema));

        assertStatus(definition, JSON.readTree("{\"name\":\"Ada\",\"age\":18}"),
                EvaluatorResult.Status.PASS, "EV_JSON_SCHEMA_VALID");
        EvaluatorResult mismatch = evaluate(definition, JSON.readTree("{\"age\":12}"), null);
        assertThat(mismatch.status()).isEqualTo(EvaluatorResult.Status.FAIL);
        assertThat(mismatch.reasonCode()).isEqualTo("EV_JSON_SCHEMA_MISMATCH");
        assertThat(mismatch.details().path("failurePaths").size()).isBetween(1, 20);
        assertThat(mismatch.details().path("totalFailures").asInt()).isGreaterThanOrEqualTo(1);

        EvaluatorDefinition invalid = definition("invalid-schema", "JSON_SCHEMA",
                JSON.readTree("{\"schema\":{\"type\":\"not-a-json-type\"}}"));
        assertStatus(invalid, JSON.readTree("{}"), EvaluatorResult.Status.ERROR,
                "EV_JSON_SCHEMA_INVALID_SCHEMA");
    }

    @Test
    void jsonSchemaBoundsReportedFailurePaths() throws Exception {
        var required = JSON.createArrayNode();
        for (int index = 0; index < 30; index++) required.add("field" + index);
        JsonNode schema = JSON.createObjectNode().put("type", "object").set("required", required);
        EvaluatorResult result = evaluate(definition("bounded", "JSON_SCHEMA",
                JSON.createObjectNode().set("schema", schema)), JSON.readTree("{}"), null);

        assertThat(result.status()).isEqualTo(EvaluatorResult.Status.FAIL);
        assertThat(result.details().path("failurePaths").size()).isLessThanOrEqualTo(20);
    }

    @Test
    void toolCalledHonorsInclusiveCountBoundsAndMissingTraceIsError() throws Exception {
        EvaluatorDefinition definition = definition("called", "TOOL_CALLED",
                JSON.readTree("{\"name\":\"search\",\"minCount\":1,\"maxCount\":2}"));
        List<EvaluatorInput.ToolCall> oneCall = List.of(new EvaluatorInput.ToolCall("search", 0));

        assertToolStatus(definition, oneCall, EvaluatorResult.Status.PASS, "EV_TOOL_CALLED_COUNT_MATCH");
        assertToolStatus(definition, List.of(), EvaluatorResult.Status.FAIL, "EV_TOOL_CALLED_COUNT_MISMATCH");
        assertToolStatus(definition, null, EvaluatorResult.Status.ERROR, "EV_TOOL_CALLED_TRACE_MISSING");
    }

    @Test
    void toolSequenceSupportsSubsequenceAndContiguousModes() throws Exception {
        List<EvaluatorInput.ToolCall> calls = List.of(
                new EvaluatorInput.ToolCall("retrieve", 0),
                new EvaluatorInput.ToolCall("audit", 1),
                new EvaluatorInput.ToolCall("answer", 2));
        EvaluatorDefinition interleaved = definition("sequence", "TOOL_SEQUENCE",
                JSON.readTree("{\"names\":[\"retrieve\",\"answer\"]}"));
        EvaluatorDefinition contiguous = definition("contiguous", "TOOL_SEQUENCE",
                JSON.readTree("{\"names\":[\"retrieve\",\"answer\"],\"allowInterleaving\":false}"));

        assertToolStatus(interleaved, calls, EvaluatorResult.Status.PASS, "EV_TOOL_SEQUENCE_MATCH");
        assertToolStatus(contiguous, calls, EvaluatorResult.Status.FAIL, "EV_TOOL_SEQUENCE_MISMATCH");
        assertToolStatus(interleaved, null, EvaluatorResult.Status.ERROR, "EV_TOOL_SEQUENCE_TRACE_MISSING");
    }

    private void assertStatus(EvaluatorDefinition definition, JsonNode actual,
                              EvaluatorResult.Status status, String reason) {
        EvaluatorResult result = evaluate(definition, actual, null);
        assertThat(result.status()).isEqualTo(status);
        assertThat(result.reasonCode()).isEqualTo(reason);
    }

    private void assertToolStatus(EvaluatorDefinition definition, List<EvaluatorInput.ToolCall> calls,
                                  EvaluatorResult.Status status, String reason) {
        EvaluatorResult result = evaluate(definition, null, calls);
        assertThat(result.status()).isEqualTo(status);
        assertThat(result.reasonCode()).isEqualTo(reason);
    }

    private EvaluatorResult evaluate(EvaluatorDefinition definition, JsonNode actual,
                                     List<EvaluatorInput.ToolCall> calls) {
        EvaluatorInput input = new EvaluatorInput("case-1", null, actual, calls,
                new EvaluatorInput.Measurements(null, null, null, null, null, null));
        return registry.evaluate(List.of(definition), input).getFirst();
    }

    private EvaluatorDefinition definition(String id, String type, JsonNode config) {
        return new EvaluatorDefinition(id, type, "1.0.0", true, config);
    }
}
