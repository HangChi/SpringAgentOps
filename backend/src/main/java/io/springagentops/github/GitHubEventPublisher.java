package io.springagentops.github;

@FunctionalInterface
public interface GitHubEventPublisher {
    void publish(GitHubEventAccepted event, String idempotencyKey);
}
