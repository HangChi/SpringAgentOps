package io.springagentops.evaluation;

final class EvaluationQueryValidation {

    private EvaluationQueryValidation() {
    }

    static void validatePage(int limit, String cursor) {
        if (limit < 1 || limit > 100) {
            throw invalidQuery("limit must be between 1 and 100");
        }
        if (cursor != null && cursor.length() > 4096) {
            throw invalidQuery("cursor is too long");
        }
    }

    static EvaluationException invalidQuery(String message) {
        return new EvaluationException(400, "INVALID_QUERY", message);
    }
}
