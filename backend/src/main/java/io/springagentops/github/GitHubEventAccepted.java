package io.springagentops.github;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record GitHubEventAccepted(String eventType, String deliveryId, String event, String action,
                                  long installationId, List<Repository> repositories,
                                  Long pullRequestNumber, String headSha, String baseSha,
                                  Long checkRunId, Long senderId,
                                  String accountNodeId, String accountLogin,
                                  Map<String, String> permissions, String repositorySelection,
                                  Instant acceptedAt) {
    public GitHubEventAccepted {
        eventType = "github.event-accepted.v1";
        repositories = List.copyOf(repositories);
        permissions = Map.copyOf(permissions);
    }

    public record Repository(String nodeId, long databaseId, String fullName) { }
}
