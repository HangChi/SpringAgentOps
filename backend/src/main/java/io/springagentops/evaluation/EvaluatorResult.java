package io.springagentops.evaluation;

import com.fasterxml.jackson.databind.JsonNode;

public record EvaluatorResult(String definitionId, Status status, Double score, String reasonCode,
                              JsonNode details, String evaluatorType, String evaluatorVersion,
                              String configDigest) {
    public enum Status { PASS, FAIL, ERROR }

    public EvaluatorResult {
        if (status == null || reasonCode == null || reasonCode.isBlank()) {
            throw new IllegalArgumentException("evaluator status and reasonCode are required");
        }
        if (status == Status.PASS && !Double.valueOf(1.0).equals(score)
                || status == Status.FAIL && !Double.valueOf(0.0).equals(score)
                || status == Status.ERROR && score != null) {
            throw new IllegalArgumentException("boolean evaluator score must match status");
        }
        if (details == null || !details.isObject()) {
            throw new IllegalArgumentException("evaluator details must be a JSON object");
        }
        details = details.deepCopy();
    }

    public static EvaluatorResult pass(String reason, JsonNode details) {
        return new EvaluatorResult(null, Status.PASS, 1.0, reason, details, null, null, null);
    }
    public static EvaluatorResult fail(String reason, JsonNode details) {
        return new EvaluatorResult(null, Status.FAIL, 0.0, reason, details, null, null, null);
    }
    public static EvaluatorResult error(String reason, JsonNode details) {
        return new EvaluatorResult(null, Status.ERROR, null, reason, details, null, null, null);
    }
    EvaluatorResult metadata(EvaluatorDefinition definition, String digest, JsonNode safeDetails) {
        return new EvaluatorResult(definition.id(), status, score, reasonCode, safeDetails,
                definition.type(), definition.version(), digest);
    }
    @Override public JsonNode details() { return details.deepCopy(); }
}
