package io.springagentops.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;

/** Authorized Project and Environment lifecycle application service. */
@Transactional
public class ProjectManagement {

    private final ProjectRepository projects;
    private final ProjectAuthorizationPolicy authorization;
    private final AuditPort audit;
    private final Clock clock;

    public ProjectManagement(
            ProjectRepository projects,
            ProjectAuthorizationPolicy authorization,
            AuditPort audit,
            Clock clock) {
        this.projects = Objects.requireNonNull(projects, "projects");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public Project bootstrapProject(String organizationId, String name, String ownerUserId) {
        Instant now = clock.instant();
        Project project = new Project(
                UUID.randomUUID(), organizationId, name, Project.State.ACTIVE, now, now, 1);
        Project inserted = projects.insert(project, ownerUserId);
        append(ownerUserId, project.id(), "PROJECT_CREATED", project.id().toString(),
                Map.of("name", name, "organizationId", organizationId));
        return inserted;
    }

    public Project getProject(ProjectPrincipal actor, UUID projectId) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.PROJECT_READ, project);
        return project;
    }

    public Project renameProject(ProjectPrincipal actor, UUID projectId, String name) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.PROJECT_UPDATE, project);
        Project changed = new Project(
                project.id(), project.organizationId(), name, project.state(),
                project.createdAt(), clock.instant(), project.version() + 1);
        Project updated = projects.update(changed, project.version());
        append(actor.userId(), projectId, "PROJECT_UPDATED", projectId.toString(),
                Map.of("before", project.name(), "after", name));
        return updated;
    }

    public Project archiveProject(ProjectPrincipal actor, UUID projectId) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.PROJECT_ARCHIVE, project);
        Project changed = new Project(
                project.id(), project.organizationId(), project.name(), Project.State.ARCHIVED,
                project.createdAt(), clock.instant(), project.version() + 1);
        Project updated = projects.update(changed, project.version());
        append(actor.userId(), projectId, "PROJECT_ARCHIVED", projectId.toString(),
                Map.of("state", "ARCHIVED"));
        return updated;
    }

    public void setMembership(
            ProjectPrincipal actor, UUID projectId, String userId, ProjectRole role) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.MEMBERSHIP_MANAGE, project);
        projects.setMembership(projectId, userId, Objects.requireNonNull(role, "role"));
        append(actor.userId(), projectId, "MEMBERSHIP_SET", userId,
                Map.of("role", role.name()));
    }

    public ProjectEnvironment createEnvironment(
            ProjectPrincipal actor, UUID projectId, String name) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.ENVIRONMENT_MANAGE, project);
        ProjectEnvironment environment = new ProjectEnvironment(
                UUID.randomUUID(), projectId, name, clock.instant(), false);
        ProjectEnvironment inserted = projects.insertEnvironment(environment);
        append(actor.userId(), projectId, "ENVIRONMENT_CREATED", environment.id().toString(),
                Map.of("name", name));
        return inserted;
    }

    public ProjectEnvironment getEnvironment(
            ProjectPrincipal actor, UUID projectId, UUID environmentId) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.ENVIRONMENT_READ, project);
        return environment(projectId, environmentId);
    }

    public ProjectEnvironment renameEnvironment(
            ProjectPrincipal actor, UUID projectId, UUID environmentId, String name) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.ENVIRONMENT_MANAGE, project);
        ProjectEnvironment current = environment(projectId, environmentId);
        ProjectEnvironment changed = new ProjectEnvironment(
                current.id(), current.projectId(), name, current.createdAt(), current.archived());
        ProjectEnvironment updated = projects.updateEnvironment(changed);
        append(actor.userId(), projectId, "ENVIRONMENT_UPDATED", environmentId.toString(),
                Map.of("before", current.name(), "after", name));
        return updated;
    }

    public ProjectEnvironment archiveEnvironment(
            ProjectPrincipal actor, UUID projectId, UUID environmentId) {
        Project project = scoped(actor, projectId);
        require(actor, ProjectPermission.ENVIRONMENT_MANAGE, project);
        ProjectEnvironment current = environment(projectId, environmentId);
        ProjectEnvironment changed = new ProjectEnvironment(
                current.id(), current.projectId(), current.name(), current.createdAt(), true);
        ProjectEnvironment updated = projects.updateEnvironment(changed);
        append(actor.userId(), projectId, "ENVIRONMENT_ARCHIVED", environmentId.toString(),
                Map.of("archived", true));
        return updated;
    }

    public ProjectSettingsView settings(ProjectPrincipal actor, String slug, int limit) {
        Project project = scoped(actor, actor == null ? null : actor.projectId());
        require(actor, ProjectPermission.PROJECT_READ, project);
        return new ProjectSettingsView(slug, project, projects.listEnvironments(project.id(), limit),
                actor.role() == ProjectRole.OWNER && project.state() == Project.State.ACTIVE);
    }

    public record ProjectSettingsView(String slug, Project project,
                                      List<ProjectEnvironment> environments, boolean canManage) {
        public ProjectSettingsView { environments = List.copyOf(environments); }
    }

    private ProjectEnvironment environment(UUID projectId, UUID environmentId) {
        if (environmentId == null) {
            throw new ProjectAccessDeniedException();
        }
        return projects.findEnvironment(projectId, environmentId)
                .orElseThrow(ProjectAccessDeniedException::new);
    }

    private Project scoped(ProjectPrincipal actor, UUID projectId) {
        if (actor == null || projectId == null || !actor.projectId().equals(projectId)) {
            throw new ProjectAccessDeniedException();
        }
        return projects.find(projectId).orElseThrow(ProjectAccessDeniedException::new);
    }

    private void require(
            ProjectPrincipal actor, ProjectPermission permission, Project project) {
        if (!authorization.isAllowed(
                actor.role(), permission, project.state() == Project.State.ARCHIVED)) {
            throw new ProjectAccessDeniedException();
        }
    }

    private void append(
            String actorId,
            UUID projectId,
            String action,
            String target,
            Map<String, ?> values) {
        audit.append(new AuditEvent(
                UUID.randomUUID(), actorId, clock.instant(), projectId, action, target,
                AuditSummary.digest(values)));
    }
}
