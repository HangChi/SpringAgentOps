package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class EvaluatorRegistryTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final EvaluatorInput INPUT = new EvaluatorInput("case-1", null, null, null, null);

    @Test
    void enabledDefinitionsAreOrderIndependentAndCarryStableMetadata() throws Exception {
        EvaluatorRegistry registry = BuiltInEvaluators.registry(JSON);
        EvaluatorDefinition second = definition("b", "MAX_LATENCY", true, "{\"maximumMs\":20}");
        EvaluatorDefinition first = definition("a", "MAX_LATENCY", true, "{\"maximumMs\":10}");
        EvaluatorInput input = new EvaluatorInput("case-1", null, null, null,
                new EvaluatorInput.Measurements(10L, null, null, null, null, null));

        byte[] forward = JSON.writeValueAsBytes(registry.evaluate(List.of(first, second), input));
        byte[] reverse = JSON.writeValueAsBytes(registry.evaluate(List.of(second, first), input));
        assertThat(reverse).isEqualTo(forward);
        EvaluatorResult result = registry.evaluate(List.of(first), input).getFirst();
        assertThat(result.definitionId()).isEqualTo("a");
        assertThat(result.evaluatorType()).isEqualTo("MAX_LATENCY");
        assertThat(result.evaluatorVersion()).isEqualTo(BuiltInEvaluators.VERSION);
        assertThat(result.configDigest()).matches("[0-9a-f]{64}");
        for (int repetition = 0; repetition < 100; repetition++) {
            assertThat(JSON.writeValueAsBytes(registry.evaluate(List.of(first, second), input))).isEqualTo(forward);
        }
    }

    @Test
    void disabledDefinitionsAreNotInvokedOrReturned() throws Exception {
        AtomicInteger invocations = new AtomicInteger();
        EvaluatorPlugin plugin = plugin(invocations, JSON.createObjectNode());
        EvaluatorRegistry registry = new EvaluatorRegistry(List.of(plugin), JSON);

        assertThat(registry.evaluate(List.of(definition("off", "TEST", false, "{}")), INPUT)).isEmpty();
        assertThat(invocations).hasValue(0);
    }

    @Test
    void unknownVersionsAndDuplicateDefinitionIdsFailFast() throws Exception {
        EvaluatorRegistry registry = BuiltInEvaluators.registry(JSON);
        EvaluatorDefinition unknown = new EvaluatorDefinition("unknown", "EXACT_MATCH", "2.0.0", true,
                JSON.createObjectNode());
        assertThatThrownBy(() -> registry.evaluate(List.of(unknown), INPUT))
                .isInstanceOfSatisfying(EvaluationException.class,
                        error -> assertThat(error.code()).isEqualTo("EVALUATOR_UNKNOWN"));

        EvaluatorDefinition duplicate = definition("same", "MAX_LATENCY", true, "{\"maximumMs\":1}");
        assertThatThrownBy(() -> registry.validateDefinitions(List.of(duplicate, duplicate)))
                .isInstanceOfSatisfying(EvaluationException.class,
                        error -> assertThat(error.code()).isEqualTo("EVALUATOR_CONFIG_INVALID"));
        EvaluatorDefinition invalid = definition("invalid", "MAX_LATENCY", true, "{\"maximumMs\":-1}");
        assertThatThrownBy(() -> registry.validateDefinitions(List.of(invalid)))
                .isInstanceOfSatisfying(EvaluationException.class,
                        error -> assertThat(error.code()).isEqualTo("EVALUATOR_CONFIG_INVALID"));
    }

    @Test
    void oversizedDetailsAreReplacedWithoutLeakingOriginalContent() throws Exception {
        String secret = "sensitive-" + "x".repeat(20_000);
        EvaluatorRegistry registry = new EvaluatorRegistry(List.of(
                plugin(new AtomicInteger(), JSON.createObjectNode().put("raw", secret))), JSON);
        EvaluatorResult result = registry.evaluate(
                List.of(definition("safe", "TEST", true, "{}")), INPUT).getFirst();

        byte[] serialized = JSON.writeValueAsBytes(result.details());
        assertThat(serialized.length).isLessThanOrEqualTo(16 * 1024);
        assertThat(result.details().path("truncated").asBoolean()).isTrue();
        assertThat(new String(serialized, java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("sensitive-");
    }

    @Test
    void definitionsInputsAndResultsDoNotExposeMutableJsonState() throws Exception {
        EvaluatorDefinition definition = definition("latency", "MAX_LATENCY", true, "{\"maximumMs\":10}");
        ((com.fasterxml.jackson.databind.node.ObjectNode) definition.config()).put("maximumMs", 0);
        EvaluatorInput input = new EvaluatorInput("case-1", null, JSON.readTree("{\"answer\":42}"), null,
                new EvaluatorInput.Measurements(10L, null, null, null, null, null));
        ((com.fasterxml.jackson.databind.node.ObjectNode) input.actual()).put("answer", 0);

        EvaluatorResult result = BuiltInEvaluators.registry(JSON).evaluate(List.of(definition), input).getFirst();
        assertThat(result.status()).isEqualTo(EvaluatorResult.Status.PASS);
        ((com.fasterxml.jackson.databind.node.ObjectNode) result.details()).put("actualMs", 999);
        assertThat(result.details().path("actualMs").asLong()).isEqualTo(10);
        assertThat(input.actual().path("answer").asInt()).isEqualTo(42);
    }

    private static EvaluatorPlugin plugin(AtomicInteger invocations, JsonNode details) {
        return new EvaluatorPlugin() {
            public String type() { return "TEST"; }
            public String version() { return "1.0.0"; }
            public void validate(JsonNode config) { }
            public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
                invocations.incrementAndGet();
                return EvaluatorResult.pass("EV_TEST_PASS", details);
            }
        };
    }

    private static EvaluatorDefinition definition(String id, String type, boolean enabled, String config)
            throws Exception {
        return new EvaluatorDefinition(id, type, "1.0.0", enabled, JSON.readTree(config));
    }
}
