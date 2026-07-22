package io.springagentops.evaluation;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class BuiltInTextEvaluatorsTest {
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private final EvaluatorRegistry registry = BuiltInEvaluators.registry(JSON);

    @Test
    void exactMatchDefaultsToUnmodifiedUnicodeCodePointComparison() {
        assertStatus(definition("exact", "EXACT_MATCH", "{}"), input(text("Straße"), text("Straße")),
                EvaluatorResult.Status.PASS, "EV_EXACT_MATCH_MATCH");
        assertStatus(definition("exact", "EXACT_MATCH", "{}"), input(text("Straße"), text("STRASSE")),
                EvaluatorResult.Status.FAIL, "EV_EXACT_MATCH_MISMATCH");
        assertStatus(definition("exact", "EXACT_MATCH", "{}"), input(text(" café "), text("café")),
                EvaluatorResult.Status.FAIL, "EV_EXACT_MATCH_MISMATCH");
    }

    @Test
    void exactMatchAppliesOnlyExplicitStringAndStructuralOptions() throws Exception {
        var normalized = definition("normalized", "EXACT_MATCH",
                "{\"trim\":true,\"caseInsensitive\":true}");
        assertStatus(normalized, input(text(" Café "), text("café")),
                EvaluatorResult.Status.PASS, "EV_EXACT_MATCH_MATCH");

        JsonNode expected = JSON.readTree("{\"a\":1,\"nested\":{\"b\":2}}");
        JsonNode reordered = JSON.readTree("{\"nested\":{\"b\":2},\"a\":1}");
        assertStatus(definition("json", "EXACT_MATCH", "{\"jsonStructural\":true}"),
                input(expected, reordered), EvaluatorResult.Status.PASS, "EV_EXACT_MATCH_MATCH");
        assertStatus(definition("strings", "EXACT_MATCH", "{}"), input(expected, reordered),
                EvaluatorResult.Status.ERROR, "EV_EXACT_MATCH_TYPE_UNSUPPORTED");
    }

    @Test
    void exactAndContainsReportMissingOrEmptyExpectedAsErrorsWithoutEchoingContent() {
        EvaluatorResult missing = evaluate(definition("exact", "EXACT_MATCH", "{}"), input(null, text("secret")));
        assertThat(missing.status()).isEqualTo(EvaluatorResult.Status.ERROR);
        assertThat(missing.reasonCode()).isEqualTo("EV_EXACT_MATCH_EXPECTED_MISSING");
        assertThat(missing.details().toString()).doesNotContain("secret");

        EvaluatorResult empty = evaluate(definition("contains", "CONTAINS", "{}"), input(text(""), text("secret")));
        assertThat(empty.status()).isEqualTo(EvaluatorResult.Status.ERROR);
        assertThat(empty.reasonCode()).isEqualTo("EV_CONTAINS_EXPECTED_EMPTY");
        assertThat(empty.details().toString()).doesNotContain("secret");
    }

    @Test
    void containsUsesLiteralSubstringAndOptionalCaseFolding() {
        assertStatus(definition("contains", "CONTAINS", "{}"), input(text("agent"), text("spring-agent-ops")),
                EvaluatorResult.Status.PASS, "EV_CONTAINS_FOUND");
        assertStatus(definition("contains", "CONTAINS", "{}"), input(text("Agent"), text("agent")),
                EvaluatorResult.Status.FAIL, "EV_CONTAINS_NOT_FOUND");
        assertStatus(definition("contains", "CONTAINS", "{\"caseInsensitive\":true}"),
                input(text("Agent"), text("agent")), EvaluatorResult.Status.PASS, "EV_CONTAINS_FOUND");
    }

    private EvaluatorResult evaluate(EvaluatorDefinition definition, EvaluatorInput input) {
        return registry.evaluate(List.of(definition), input).getFirst();
    }

    private void assertStatus(EvaluatorDefinition definition, EvaluatorInput input,
                              EvaluatorResult.Status status, String reason) {
        EvaluatorResult result = evaluate(definition, input);
        assertThat(result.status()).isEqualTo(status);
        assertThat(result.reasonCode()).isEqualTo(reason);
        if (status == EvaluatorResult.Status.PASS) {
            assertThat(result.score()).isEqualTo(1.0);
        } else if (status == EvaluatorResult.Status.FAIL) {
            assertThat(result.score()).isEqualTo(0.0);
        } else {
            assertThat(result.score()).isNull();
        }
    }

    private EvaluatorDefinition definition(String id, String type, String config) {
        try {
            return new EvaluatorDefinition(id, type, "1.0.0", true, JSON.readTree(config));
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }

    private static EvaluatorInput input(JsonNode expected, JsonNode actual) {
        return new EvaluatorInput("case-1", expected, actual, null,
                new EvaluatorInput.Measurements(null, null, null, null, null, null));
    }
    private static JsonNode text(String value) { return JSON.getNodeFactory().textNode(value); }
}
