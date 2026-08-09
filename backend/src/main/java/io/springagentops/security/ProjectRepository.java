package io.springagentops.security;

import java.util.Optional;
import java.util.UUID;

/** Every lookup and mutation is explicitly Project-scoped. */
public interface ProjectRepository {
    Project insert(Project project, String ownerUserId);
    Optional<Project> find(UUID projectId);
    Project update(Project project, long expectedVersion);
    void setMembership(UUID projectId, String userId, ProjectRole role);
    Optional<ProjectRole> role(UUID projectId, String userId);
    ProjectEnvironment insertEnvironment(ProjectEnvironment environment);
    Optional<ProjectEnvironment> findEnvironment(UUID projectId, UUID environmentId);
    default Optional<ProjectEnvironment> findEnvironmentByName(UUID projectId, String name) {
        return Optional.empty();
    }
    ProjectEnvironment updateEnvironment(ProjectEnvironment environment);
}
