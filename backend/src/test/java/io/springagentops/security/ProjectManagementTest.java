package io.springagentops.security;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class ProjectManagementTest {

    private final MemoryProjects projects = new MemoryProjects();
    private final List<AuditEvent> audit = new ArrayList<>();
    private ProjectManagement management;
    private Project ownerProject;
    private ProjectPrincipal owner;

    @BeforeEach
    void setUp() {
        management = new ProjectManagement(
                projects,
                new ProjectAuthorizationPolicy(),
                audit::add,
                Clock.fixed(Instant.parse("2026-07-26T00:00:00Z"), ZoneOffset.UTC));
        ownerProject = management.bootstrapProject("default", "payments", "alice");
        owner = new ProjectPrincipal("alice", ownerProject.id(), ProjectRole.OWNER);
        audit.clear();
    }

    @Test
    void ownerCanManageProjectMembershipAndEnvironmentWithAppendOnlyAudit() {
        Project renamed = management.renameProject(owner, ownerProject.id(), "payments-prod");
        management.setMembership(owner, ownerProject.id(), "bob", ProjectRole.VIEWER);
        ProjectEnvironment environment =
                management.createEnvironment(owner, ownerProject.id(), "production");
        ProjectEnvironment renamedEnvironment = management.renameEnvironment(
                owner, ownerProject.id(), environment.id(), "prod");
        ProjectEnvironment archivedEnvironment = management.archiveEnvironment(
                owner, ownerProject.id(), environment.id());

        assertThat(renamed.name()).isEqualTo("payments-prod");
        assertThat(renamedEnvironment.name()).isEqualTo("prod");
        assertThat(archivedEnvironment.archived()).isTrue();
        assertThat(management.getEnvironment(
                owner, ownerProject.id(), environment.id())).isEqualTo(archivedEnvironment);
        assertThat(projects.role(ownerProject.id(), "bob")).contains(ProjectRole.VIEWER);
        assertThat(audit).extracting(AuditEvent::action)
                .containsExactly(
                        "PROJECT_UPDATED",
                        "MEMBERSHIP_SET",
                        "ENVIRONMENT_CREATED",
                        "ENVIRONMENT_UPDATED",
                        "ENVIRONMENT_ARCHIVED");
    }

    @Test
    void aPrincipalCannotUseItsRoleAgainstAnotherProject() {
        Project other = management.bootstrapProject("default", "other", "mallory");
        audit.clear();

        assertThatThrownBy(() -> management.renameProject(owner, other.id(), "stolen"))
                .isInstanceOf(ProjectAccessDeniedException.class);
        assertThat(audit).isEmpty();
    }

    @Test
    void archivedProjectRejectsNewWritesButRemainsReadable() {
        management.archiveProject(owner, ownerProject.id());

        assertThat(management.getProject(owner, ownerProject.id()).state())
                .isEqualTo(Project.State.ARCHIVED);
        assertThatThrownBy(() ->
                management.createEnvironment(owner, ownerProject.id(), "after-archive"))
                .isInstanceOf(ProjectAccessDeniedException.class);
    }

    private static final class MemoryProjects implements ProjectRepository {
        private final Map<UUID, Project> projects = new HashMap<>();
        private final Map<String, ProjectRole> memberships = new HashMap<>();
        private final Map<UUID, ProjectEnvironment> environments = new HashMap<>();

        @Override
        public Project insert(Project project, String ownerUserId) {
            projects.put(project.id(), project);
            memberships.put(key(project.id(), ownerUserId), ProjectRole.OWNER);
            return project;
        }

        @Override
        public Optional<Project> find(UUID projectId) {
            return Optional.ofNullable(projects.get(projectId));
        }

        @Override
        public Project update(Project project, long expectedVersion) {
            Project current = projects.get(project.id());
            if (current == null || current.version() != expectedVersion) {
                throw new IllegalStateException("stale project");
            }
            projects.put(project.id(), project);
            return project;
        }

        @Override
        public void setMembership(UUID projectId, String userId, ProjectRole role) {
            memberships.put(key(projectId, userId), role);
        }

        @Override
        public Optional<ProjectRole> role(UUID projectId, String userId) {
            return Optional.ofNullable(memberships.get(key(projectId, userId)));
        }

        @Override
        public ProjectEnvironment insertEnvironment(ProjectEnvironment environment) {
            environments.put(environment.id(), environment);
            return environment;
        }

        @Override
        public Optional<ProjectEnvironment> findEnvironment(
                UUID projectId, UUID environmentId) {
            return Optional.ofNullable(environments.get(environmentId))
                    .filter(environment -> environment.projectId().equals(projectId));
        }

        @Override
        public ProjectEnvironment updateEnvironment(ProjectEnvironment environment) {
            if (!environments.containsKey(environment.id())) {
                throw new ProjectAccessDeniedException();
            }
            environments.put(environment.id(), environment);
            return environment;
        }

        private static String key(UUID projectId, String userId) {
            return projectId + ":" + userId;
        }
    }
}
