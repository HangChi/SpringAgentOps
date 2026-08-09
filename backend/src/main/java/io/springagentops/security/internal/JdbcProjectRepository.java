package io.springagentops.security.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.security.Project;
import io.springagentops.security.ProjectAccessDeniedException;
import io.springagentops.security.ProjectEnvironment;
import io.springagentops.security.ProjectMembershipLookup;
import io.springagentops.security.ProjectRepository;
import io.springagentops.security.ProjectRole;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** JDBC Project repository; every resource operation carries its Project id. */
public final class JdbcProjectRepository
        implements ProjectRepository, ProjectMembershipLookup {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public JdbcProjectRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        if (jdbc.getDataSource() == null) {
            throw new IllegalArgumentException("JdbcTemplate must have a DataSource");
        }
        this.transactions =
                new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
    }

    @Override
    public Project insert(Project project, String ownerUserId) {
        return transactions.execute(status -> {
            jdbc.update("INSERT INTO security_project "
                            + "(internal_id, organization_id, project_name, state_name, "
                            + "created_at, updated_at, version_number) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    JdbcSecurityIds.bytes(project.id()), project.organizationId(), project.name(),
                    project.state().name(), JdbcSecurityIds.timestamp(project.createdAt()),
                    JdbcSecurityIds.timestamp(project.updatedAt()), project.version());
            LocalDateTime now = JdbcSecurityIds.timestamp(project.createdAt());
            jdbc.update("INSERT INTO security_project_membership "
                            + "(project_id, user_id, role_name, created_at, updated_at) "
                            + "VALUES (?, ?, 'OWNER', ?, ?)",
                    JdbcSecurityIds.bytes(project.id()), ownerUserId, now, now);
            return project;
        });
    }

    @Override
    public Optional<Project> find(UUID projectId) {
        List<Project> values = jdbc.query(
                "SELECT internal_id, organization_id, project_name, state_name, "
                        + "created_at, updated_at, version_number "
                        + "FROM security_project WHERE internal_id = ?",
                (result, row) -> project(result),
                JdbcSecurityIds.bytes(projectId));
        return values.stream().findFirst();
    }

    @Override
    public Project update(Project project, long expectedVersion) {
        int updated = jdbc.update(
                "UPDATE security_project SET project_name = ?, state_name = ?, "
                        + "updated_at = ?, version_number = ? "
                        + "WHERE internal_id = ? AND version_number = ?",
                project.name(), project.state().name(),
                JdbcSecurityIds.timestamp(project.updatedAt()), project.version(),
                JdbcSecurityIds.bytes(project.id()), expectedVersion);
        if (updated != 1) {
            throw new IllegalStateException("Project is absent or stale");
        }
        return project;
    }

    @Override
    public void setMembership(UUID projectId, String userId, ProjectRole role) {
        LocalDateTime now = LocalDateTime.now(ZoneOffsetHolder.UTC);
        jdbc.update("INSERT INTO security_project_membership "
                        + "(project_id, user_id, role_name, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?) AS incoming "
                        + "ON DUPLICATE KEY UPDATE role_name = incoming.role_name, "
                        + "updated_at = incoming.updated_at",
                JdbcSecurityIds.bytes(projectId), userId, role.name(), now, now);
    }

    @Override
    public Optional<ProjectRole> role(UUID projectId, String userId) {
        List<ProjectRole> values = jdbc.query(
                "SELECT role_name FROM security_project_membership "
                        + "WHERE project_id = ? AND user_id = ?",
                (result, row) -> ProjectRole.valueOf(result.getString(1)),
                JdbcSecurityIds.bytes(projectId), userId);
        return values.stream().findFirst();
    }

    @Override
    public boolean isArchived(UUID projectId) {
        return find(projectId)
                .map(project -> project.state() == Project.State.ARCHIVED)
                .orElse(true);
    }

    @Override
    public ProjectEnvironment insertEnvironment(ProjectEnvironment environment) {
        jdbc.update("INSERT INTO security_project_environment "
                        + "(internal_id, project_id, environment_name, archived, created_at) "
                        + "VALUES (?, ?, ?, ?, ?)",
                JdbcSecurityIds.bytes(environment.id()),
                JdbcSecurityIds.bytes(environment.projectId()),
                environment.name(), environment.archived(),
                JdbcSecurityIds.timestamp(environment.createdAt()));
        return environment;
    }

    @Override
    public Optional<ProjectEnvironment> findEnvironment(
            UUID projectId, UUID environmentId) {
        List<ProjectEnvironment> values = jdbc.query(
                "SELECT internal_id, project_id, environment_name, archived, created_at "
                        + "FROM security_project_environment "
                        + "WHERE project_id = ? AND internal_id = ?",
                (result, row) -> new ProjectEnvironment(
                        JdbcSecurityIds.uuid(result.getBytes("internal_id")),
                        JdbcSecurityIds.uuid(result.getBytes("project_id")),
                        result.getString("environment_name"),
                        JdbcSecurityIds.instant(
                                result.getObject("created_at", LocalDateTime.class)),
                        result.getBoolean("archived")),
                JdbcSecurityIds.bytes(projectId),
                JdbcSecurityIds.bytes(environmentId));
        return values.stream().findFirst();
    }

    @Override
    public Optional<ProjectEnvironment> findEnvironmentByName(UUID projectId, String name) {
        List<ProjectEnvironment> values = jdbc.query(
                "SELECT internal_id, project_id, environment_name, archived, created_at "
                        + "FROM security_project_environment "
                        + "WHERE project_id = ? AND environment_name = ?",
                (result, row) -> new ProjectEnvironment(
                        JdbcSecurityIds.uuid(result.getBytes("internal_id")),
                        JdbcSecurityIds.uuid(result.getBytes("project_id")),
                        result.getString("environment_name"),
                        JdbcSecurityIds.instant(
                                result.getObject("created_at", LocalDateTime.class)),
                        result.getBoolean("archived")),
                JdbcSecurityIds.bytes(projectId),
                name);
        return values.stream().findFirst();
    }

    @Override
    public ProjectEnvironment updateEnvironment(ProjectEnvironment environment) {
        int updated = jdbc.update(
                "UPDATE security_project_environment "
                        + "SET environment_name = ?, archived = ? "
                        + "WHERE project_id = ? AND internal_id = ?",
                environment.name(),
                environment.archived(),
                JdbcSecurityIds.bytes(environment.projectId()),
                JdbcSecurityIds.bytes(environment.id()));
        if (updated != 1) {
            throw new ProjectAccessDeniedException();
        }
        return environment;
    }

    @Override
    public List<ProjectEnvironment> listEnvironments(UUID projectId, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("limit must be between 1 and 100");
        return jdbc.query("SELECT internal_id,project_id,environment_name,archived,created_at FROM security_project_environment WHERE project_id=? ORDER BY created_at ASC,internal_id ASC LIMIT ?",
                (result,row)->new ProjectEnvironment(JdbcSecurityIds.uuid(result.getBytes("internal_id")),JdbcSecurityIds.uuid(result.getBytes("project_id")),result.getString("environment_name"),JdbcSecurityIds.instant(result.getObject("created_at",LocalDateTime.class)),result.getBoolean("archived")),JdbcSecurityIds.bytes(projectId),limit);
    }

    private static Project project(ResultSet result) throws SQLException {
        return new Project(
                JdbcSecurityIds.uuid(result.getBytes("internal_id")),
                result.getString("organization_id"),
                result.getString("project_name"),
                Project.State.valueOf(result.getString("state_name")),
                JdbcSecurityIds.instant(result.getObject("created_at", LocalDateTime.class)),
                JdbcSecurityIds.instant(result.getObject("updated_at", LocalDateTime.class)),
                result.getLong("version_number"));
    }

    private static final class ZoneOffsetHolder {
        private static final java.time.ZoneOffset UTC = java.time.ZoneOffset.UTC;
    }
}
