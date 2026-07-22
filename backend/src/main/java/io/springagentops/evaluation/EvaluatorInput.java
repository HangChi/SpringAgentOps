package io.springagentops.evaluation;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

public record EvaluatorInput(String caseId, JsonNode expected, JsonNode actual,
                             List<ToolCall> toolCalls, Measurements measurements) {
    public EvaluatorInput {
        if (caseId == null || caseId.isBlank()) throw new IllegalArgumentException("caseId is required");
        expected = expected == null ? null : expected.deepCopy();
        actual = actual == null ? null : actual.deepCopy();
        toolCalls = toolCalls == null ? null : List.copyOf(toolCalls);
        measurements = measurements == null
                ? new Measurements(null, null, null, null, null, null) : measurements;
    }

    public record ToolCall(String name, int ordinal) {
        public ToolCall {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("tool name is required");
            if (ordinal < 0) throw new IllegalArgumentException("tool ordinal must not be negative");
        }
    }

    public record Measurements(Long latencyMs, Long inputTokens, Long outputTokens,
                               Long totalTokens, Long costMicros, String currency) { }

    @Override public JsonNode expected() { return expected == null ? null : expected.deepCopy(); }
    @Override public JsonNode actual() { return actual == null ? null : actual.deepCopy(); }
}
