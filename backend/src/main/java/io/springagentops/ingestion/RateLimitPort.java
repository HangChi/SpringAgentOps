package io.springagentops.ingestion;

/** Project-scoped admission control without exposing Project identifiers as metric tags. */
@FunctionalInterface
public interface RateLimitPort {

    Decision check(ProjectKeyAuthenticator.AuthenticatedProject project);

    record Decision(boolean permitted, long retryAfterSeconds) {
        public static Decision allowed() {
            return new Decision(true, 0);
        }

        public static Decision rejected(long retryAfterSeconds) {
            if (retryAfterSeconds < 1) {
                throw new IllegalArgumentException("retryAfterSeconds must be positive");
            }
            return new Decision(false, retryAfterSeconds);
        }
    }
}
