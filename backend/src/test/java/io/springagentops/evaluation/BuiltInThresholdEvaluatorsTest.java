package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class BuiltInThresholdEvaluatorsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final EvaluatorRegistry registry = BuiltInEvaluators.registry(JSON);

    @Test
    void latencyUsesMillisecondsAndInclusiveMaximum() throws Exception {
        EvaluatorDefinition definition = definition("latency", "MAX_LATENCY",
                "{\"maximumMs\":250}");
        assertStatus(definition, measurements(250L, null, null, null, null, null),
                EvaluatorResult.Status.PASS, "EV_MAX_LATENCY_WITHIN_LIMIT");
        assertStatus(definition, measurements(251L, null, null, null, null, null),
                EvaluatorResult.Status.FAIL, "EV_MAX_LATENCY_LIMIT_EXCEEDED");
        assertStatus(definition, measurements(null, null, null, null, null, null),
                EvaluatorResult.Status.ERROR, "EV_MAX_LATENCY_MEASUREMENT_MISSING");
    }

    @Test
    void tokenEvaluatorSelectsDimensionAndDerivesTotal() throws Exception {
        EvaluatorDefinition total = definition("tokens", "MAX_TOKEN_USAGE",
                "{\"maximum\":30}");
        assertStatus(total, measurements(null, 10L, 20L, null, null, null),
                EvaluatorResult.Status.PASS, "EV_MAX_TOKEN_USAGE_WITHIN_LIMIT");
        assertStatus(total, measurements(null, 10L, 21L, null, null, null),
                EvaluatorResult.Status.FAIL, "EV_MAX_TOKEN_USAGE_LIMIT_EXCEEDED");

        EvaluatorDefinition input = definition("input-tokens", "MAX_TOKEN_USAGE",
                "{\"maximum\":10,\"dimension\":\"INPUT\"}");
        assertStatus(input, measurements(null, null, 2L, null, null, null),
                EvaluatorResult.Status.ERROR, "EV_MAX_TOKEN_USAGE_MEASUREMENT_MISSING");
    }

    @Test
    void costRequiresMatchingCurrencyAndInclusiveMaximum() throws Exception {
        EvaluatorDefinition definition = definition("cost", "MAX_ESTIMATED_COST",
                "{\"maximumMicros\":1000,\"currency\":\"USD\"}");
        assertStatus(definition, measurements(null, null, null, null, 1000L, "USD"),
                EvaluatorResult.Status.PASS, "EV_MAX_ESTIMATED_COST_WITHIN_LIMIT");
        assertStatus(definition, measurements(null, null, null, null, 1001L, "USD"),
                EvaluatorResult.Status.FAIL, "EV_MAX_ESTIMATED_COST_LIMIT_EXCEEDED");
        assertStatus(definition, measurements(null, null, null, null, 1L, "EUR"),
                EvaluatorResult.Status.ERROR, "EV_MAX_ESTIMATED_COST_CURRENCY_MISMATCH");
        assertStatus(definition, measurements(null, null, null, null, null, "USD"),
                EvaluatorResult.Status.ERROR, "EV_MAX_ESTIMATED_COST_MEASUREMENT_MISSING");
    }

    private void assertStatus(EvaluatorDefinition definition, EvaluatorInput.Measurements measurements,
                              EvaluatorResult.Status status, String reason) {
        EvaluatorInput input = new EvaluatorInput("case-1", null, null, null, measurements);
        EvaluatorResult result = registry.evaluate(List.of(definition), input).getFirst();
        assertThat(result.status()).isEqualTo(status);
        assertThat(result.reasonCode()).isEqualTo(reason);
    }

    private EvaluatorDefinition definition(String id, String type, String config) throws Exception {
        JsonNode node = JSON.readTree(config);
        return new EvaluatorDefinition(id, type, "1.0.0", true, node);
    }

    private static EvaluatorInput.Measurements measurements(Long latency, Long input, Long output,
                                                             Long total, Long cost, String currency) {
        return new EvaluatorInput.Measurements(latency, input, output, total, cost, currency);
    }
}
