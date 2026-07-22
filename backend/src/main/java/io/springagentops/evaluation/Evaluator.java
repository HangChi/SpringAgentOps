package io.springagentops.evaluation;

import com.fasterxml.jackson.databind.JsonNode;

@FunctionalInterface
public interface Evaluator {
    Result evaluate(String evaluatorRef, Context context) throws Exception;

    record Context(String caseId, JsonNode expected, JsonNode actual) { }
    record Result(String evaluatorRef, String outcome, Double score, String reason) {
        public static Result pass(String reference) { return new Result(reference, "PASS", 1.0, null); }
        public static Result fail(String reference, String reason) {
            return new Result(reference, "FAIL", 0.0, reason);
        }
    }
}
