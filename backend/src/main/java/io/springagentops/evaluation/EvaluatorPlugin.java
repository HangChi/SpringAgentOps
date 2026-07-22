package io.springagentops.evaluation;

import com.fasterxml.jackson.databind.JsonNode;

public interface EvaluatorPlugin {
    String type();
    String version();
    void validate(JsonNode config);
    EvaluatorResult evaluate(JsonNode config, EvaluatorInput input);
}
