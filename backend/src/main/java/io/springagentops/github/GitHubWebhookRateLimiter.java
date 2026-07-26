package io.springagentops.github;

import java.time.Instant;

@FunctionalInterface
public interface GitHubWebhookRateLimiter {
    boolean allow(String clientKey, Instant now);

    static GitHubWebhookRateLimiter allowAll() {
        return (clientKey, now) -> true;
    }
}
