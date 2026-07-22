package io.springagentops.evaluation;

import com.fasterxml.jackson.databind.JsonNode;

public record EvaluatorDefinition(String id, String type, String version, boolean enabled, JsonNode config) {
    public EvaluatorDefinition {
        if (id == null || id.isBlank() || id.length() > 128) {
            throw new IllegalArgumentException("evaluator definition id is required and must be at most 128 characters");
        }
        if (type == null || type.isBlank() || type.length() > 64) {
            throw new IllegalArgumentException("evaluator type is required and must be at most 64 characters");
        }
        if (version == null || version.isBlank() || version.length() > 32) {
            throw new IllegalArgumentException("evaluator version is required and must be at most 32 characters");
        }
        if (config == null || !config.isObject()) {
            throw new IllegalArgumentException("evaluator config must be a JSON object");
        }
        config = config.deepCopy();
    }

    @Override public JsonNode config() { return config.deepCopy(); }
}
