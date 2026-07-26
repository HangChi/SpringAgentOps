package io.springagentops.github;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface GitHubRepositoryManagement {
    Binding bind(String projectId, String actorId, String repositoryNodeId, long installationId);
    Binding unbind(String projectId, String actorId, String repositoryNodeId, long expectedVersion);
    Optional<Binding> get(String projectId, String repositoryNodeId);
    TokenScope tokenScope(String projectId, String repositoryNodeId);

    enum BindingState { ACTIVE, DISABLED }

    record Binding(UUID id, String host, String repositoryNodeId, long repositoryId,
                   long installationId, String projectId, BindingState state, long version,
                   Instant createdAt, Instant updatedAt) { }

    record TokenScope(String host, long installationId, String repositoryNodeId,
                      long repositoryId, String projectId) { }
}
