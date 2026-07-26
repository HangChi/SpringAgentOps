package io.springagentops.github;

import java.util.List;
import java.util.UUID;

public interface EvaluationCommandPort {
    UUID start(Start command);
    Result inspect(UUID evaluationRunId, PrCheckConfiguration configuration);
    void cancel(String projectId, UUID evaluationRunId);

    record Start(String projectId, UUID suiteId, String headSha, String baselineChannel,
                 UUID gateId, long gateVersion, String idempotencyKey,
                 boolean allowCandidateSecrets) { }

    enum State { RUNNING, PASSED, FAILED, NOT_EVALUATED, EXECUTION_ERROR, TIMED_OUT }

    record Result(State state, String metrics, String detailsUrl, List<String> failures) {
        public Result {
            failures = failures == null ? List.of() : List.copyOf(failures);
        }

        public static Result running() {
            return new Result(State.RUNNING, "", null, List.of());
        }

        public static Result passed(String metrics, String detailsUrl) {
            return new Result(State.PASSED, metrics, detailsUrl, List.of());
        }

        public static Result failed(String metrics, String detailsUrl) {
            return failed(metrics, detailsUrl, List.of());
        }

        public static Result failed(String metrics, String detailsUrl, List<String> failures) {
            return new Result(State.FAILED, metrics, detailsUrl, failures);
        }

        public static Result notEvaluated(String metrics, String detailsUrl) {
            return new Result(State.NOT_EVALUATED, metrics, detailsUrl, List.of());
        }

        public static Result executionError(String metrics, String detailsUrl) {
            return new Result(State.EXECUTION_ERROR, metrics, detailsUrl, List.of());
        }

        public static Result timedOut(String metrics, String detailsUrl) {
            return new Result(State.TIMED_OUT, metrics, detailsUrl, List.of());
        }
    }
}
