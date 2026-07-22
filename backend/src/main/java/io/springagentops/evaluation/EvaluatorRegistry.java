package io.springagentops.evaluation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class EvaluatorRegistry {
    private static final int MAX_DETAILS_BYTES = 16 * 1024;
    private final Map<Key, EvaluatorPlugin> plugins;
    private final ObjectMapper json;

    public EvaluatorRegistry(List<EvaluatorPlugin> plugins, ObjectMapper json) {
        this.json = json;
        Map<Key, EvaluatorPlugin> indexed = new HashMap<>();
        for (EvaluatorPlugin plugin : plugins) {
            if (indexed.put(new Key(plugin.type(), plugin.version()), plugin) != null) {
                throw new IllegalArgumentException("duplicate evaluator plugin " + plugin.type() + "@" + plugin.version());
            }
        }
        this.plugins = Map.copyOf(indexed);
    }

    public void validateDefinitions(List<EvaluatorDefinition> definitions) {
        Set<String> ids = new HashSet<>();
        for (EvaluatorDefinition definition : definitions == null ? List.<EvaluatorDefinition>of() : definitions) {
            if (!ids.add(definition.id())) {
                throw invalid("duplicate evaluator definition id: " + definition.id());
            }
            EvaluatorPlugin plugin = require(definition);
            try {
                plugin.validate(definition.config());
            } catch (EvaluationException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                throw invalid("invalid evaluator definition " + definition.id());
            }
        }
    }

    public List<EvaluatorResult> evaluate(List<EvaluatorDefinition> definitions, EvaluatorInput input) {
        List<EvaluatorDefinition> enabled = (definitions == null ? List.<EvaluatorDefinition>of() : definitions)
                .stream().filter(EvaluatorDefinition::enabled)
                .sorted(Comparator.comparing(EvaluatorDefinition::id)).toList();
        Set<String> ids = new HashSet<>();
        return enabled.stream().map(definition -> {
            if (!ids.add(definition.id())) throw invalid("duplicate evaluator definition id: " + definition.id());
            EvaluatorPlugin plugin = require(definition);
            EvaluatorResult result;
            try {
                result = plugin.evaluate(definition.config(), input);
            } catch (RuntimeException exception) {
                result = EvaluatorResult.error("EV_" + definition.type() + "_INVALID_CONFIG", json.createObjectNode());
            }
            JsonNode details = bounded(result.details());
            return result.metadata(definition, digest(definition.config()), details);
        }).toList();
    }

    private EvaluatorPlugin require(EvaluatorDefinition definition) {
        EvaluatorPlugin plugin = plugins.get(new Key(definition.type(), definition.version()));
        if (plugin == null) {
            throw new EvaluationException(400, "EVALUATOR_UNKNOWN",
                    "unknown evaluator type/version " + definition.type() + "@" + definition.version());
        }
        return plugin;
    }

    private JsonNode bounded(JsonNode details) {
        try {
            if (json.writeValueAsBytes(details).length <= MAX_DETAILS_BYTES) return details;
            return json.createObjectNode().put("truncated", true);
        } catch (Exception exception) {
            return json.createObjectNode().put("unavailable", true);
        }
    }

    private String digest(JsonNode config) {
        try {
            byte[] bytes = json.writeValueAsString(canonical(config)).getBytes(StandardCharsets.UTF_8);
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception exception) {
            throw new IllegalStateException("cannot digest evaluator config", exception);
        }
    }

    private JsonNode canonical(JsonNode value) {
        if (value.isObject()) {
            ObjectNode result = json.createObjectNode();
            value.propertyStream().sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> result.set(entry.getKey(), canonical(entry.getValue())));
            return result;
        }
        if (value.isArray()) {
            ArrayNode result = json.createArrayNode();
            value.forEach(item -> result.add(canonical(item)));
            return result;
        }
        return value.deepCopy();
    }

    private static EvaluationException invalid(String message) {
        return new EvaluationException(400, "EVALUATOR_CONFIG_INVALID", message);
    }
    private record Key(String type, String version) { }
}
