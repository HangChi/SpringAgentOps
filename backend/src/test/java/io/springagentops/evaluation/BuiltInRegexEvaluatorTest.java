package io.springagentops.evaluation;

import java.time.Duration;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

final class BuiltInRegexEvaluatorTest {
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private final EvaluatorRegistry registry = BuiltInEvaluators.registry(JSON);

    @Test
    void fullAndPartialModesAreExplicit() throws Exception {
        assertThat(evaluate("{\"pattern\":\"agent\",\"mode\":\"FULL\"}", "spring-agent-ops").status())
                .isEqualTo(EvaluatorResult.Status.FAIL);
        assertThat(evaluate("{\"pattern\":\"agent\",\"mode\":\"PARTIAL\"}", "spring-agent-ops").status())
                .isEqualTo(EvaluatorResult.Status.PASS);
        assertThat(evaluate("{\"pattern\":\"agent\",\"mode\":\"FULL\"}", "agent").reasonCode())
                .isEqualTo("EV_REGEX_MATCH_MATCH");
    }

    @Test
    void unsupportedBacktrackingFeaturesAndInvalidPatternsReturnError() throws Exception {
        EvaluatorResult backreference = evaluate("{\"pattern\":\"^(a+)\\\\1$\",\"mode\":\"FULL\"}", "aaaa");
        assertThat(backreference.status()).isEqualTo(EvaluatorResult.Status.ERROR);
        assertThat(backreference.reasonCode()).isEqualTo("EV_REGEX_MATCH_INVALID_PATTERN");
        assertThat(backreference.details().toString()).doesNotContain("aaaa");

        EvaluatorResult invalid = evaluate("{\"pattern\":\"[unterminated\",\"mode\":\"FULL\"}", "value");
        assertThat(invalid.status()).isEqualTo(EvaluatorResult.Status.ERROR);
        assertThat(invalid.reasonCode()).isEqualTo("EV_REGEX_MATCH_INVALID_PATTERN");
    }

    @Test
    void patternAndInputLimitsAreBoundedAndMatchingIsLinearTime() throws Exception {
        String oversizedPattern = "a".repeat(1025);
        EvaluatorResult pattern = evaluate(JSON.createObjectNode().put("pattern", oversizedPattern)
                .put("mode", "FULL").toString(), "a");
        assertThat(pattern.status()).isEqualTo(EvaluatorResult.Status.ERROR);
        assertThat(pattern.reasonCode()).isEqualTo("EV_REGEX_MATCH_PATTERN_LIMIT_EXCEEDED");

        EvaluatorResult input = evaluate("{\"pattern\":\"a+\",\"mode\":\"FULL\",\"maxInputCodePoints\":8}",
                "a".repeat(9));
        assertThat(input.status()).isEqualTo(EvaluatorResult.Status.ERROR);
        assertThat(input.reasonCode()).isEqualTo("EV_REGEX_MATCH_INPUT_LIMIT_EXCEEDED");

        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            EvaluatorResult safe = evaluate("{\"pattern\":\"(a+)+$\",\"mode\":\"FULL\","
                    + "\"maxInputCodePoints\":20000}", "a".repeat(19_999) + "!");
            assertThat(safe.status()).isEqualTo(EvaluatorResult.Status.FAIL);
        });
    }

    private EvaluatorResult evaluate(String config, String actual) throws Exception {
        EvaluatorDefinition definition = new EvaluatorDefinition("regex", "REGEX_MATCH", "1.0.0", true,
                JSON.readTree(config));
        EvaluatorInput input = new EvaluatorInput("case-1", null, JSON.getNodeFactory().textNode(actual),
                null, new EvaluatorInput.Measurements(null, null, null, null, null, null));
        return registry.evaluate(List.of(definition), input).getFirst();
    }
}
