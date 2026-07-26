package io.springagentops.github.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.github.GitHubAppException;
import io.springagentops.github.GitHubAuditPort;
import io.springagentops.github.GitHubRepositoryManagement;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcGitHubRepositoryManagement implements GitHubRepositoryManagement {
    private static final String HOST = "github.com";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final GitHubAuditPort audit;

    public JdbcGitHubRepositoryManagement(JdbcTemplate jdbc, TransactionTemplate transactions,
                                          Clock clock, GitHubAuditPort audit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.clock = clock;
        this.audit = audit;
    }

    @Override
    public Binding bind(String projectId, String actorId, String repositoryNodeId,
                        long installationId) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        String node = required(repositoryNodeId, "repositoryNodeId", 255);
        if (installationId < 1) throw invalid("installationId must be positive");
        return transactions.execute(status -> {
            RepositoryRow repository = requireActiveRepository(node, installationId);
            Binding existing = find(node, true).orElse(null);
            Instant now = clock.instant();
            Binding result;
            if (existing == null) {
                UUID id = UUID.randomUUID();
                jdbc.update("INSERT INTO github_repository_binding (internal_id,host_name,"
                                + "repository_node_id,installation_id,project_id,state_name,"
                                + "version_number,created_at,updated_at) VALUES (?,?,?,?,?,'ACTIVE',1,?,?)",
                        JdbcGitHubAuditPort.bytes(id), HOST, node, installationId, project,
                        timestamp(now), timestamp(now));
                result = new Binding(id, HOST, node, repository.repositoryId(), installationId,
                        project, BindingState.ACTIVE, 1, now, now);
            } else if (existing.state() == BindingState.ACTIVE) {
                if (!project.equals(existing.projectId())) throw alreadyBound();
                return existing;
            } else {
                long version = Math.addExact(existing.version(), 1);
                jdbc.update("UPDATE github_repository_binding SET installation_id=?,project_id=?,"
                                + "state_name='ACTIVE',version_number=?,updated_at=? WHERE internal_id=?",
                        installationId, project, version, timestamp(now),
                        JdbcGitHubAuditPort.bytes(existing.id()));
                result = new Binding(existing.id(), HOST, node, repository.repositoryId(),
                        installationId, project, BindingState.ACTIVE, version,
                        existing.createdAt(), now);
            }
            audit.record(project, actor, "GITHUB_REPOSITORY_BOUND", "GITHUB_REPOSITORY", node,
                    summary(node, installationId, result.version()), now);
            return result;
        });
    }

    @Override
    public Binding unbind(String projectId, String actorId, String repositoryNodeId,
                          long expectedVersion) {
        String project = required(projectId, "projectId", 128);
        String actor = required(actorId, "actorId", 128);
        String node = required(repositoryNodeId, "repositoryNodeId", 255);
        if (expectedVersion < 1) throw invalid("expectedVersion must be positive");
        return transactions.execute(status -> {
            Binding before = find(node, true).orElseThrow(JdbcGitHubRepositoryManagement::notFound);
            if (!project.equals(before.projectId())) throw notFound();
            if (before.version() != expectedVersion) {
                throw new GitHubAppException(409, "BINDING_VERSION_CONFLICT",
                        "repository binding version changed");
            }
            if (before.state() == BindingState.DISABLED) return before;
            Instant now = clock.instant();
            long version = Math.addExact(before.version(), 1);
            jdbc.update("UPDATE github_repository_binding SET state_name='DISABLED',"
                            + "version_number=?,updated_at=? WHERE internal_id=?",
                    version, timestamp(now), JdbcGitHubAuditPort.bytes(before.id()));
            audit.record(project, actor, "GITHUB_REPOSITORY_UNBOUND", "GITHUB_REPOSITORY", node,
                    summary(node, before.installationId(), version), now);
            return new Binding(before.id(), before.host(), before.repositoryNodeId(),
                    before.repositoryId(), before.installationId(), project, BindingState.DISABLED,
                    version, before.createdAt(), now);
        });
    }

    @Override
    public Optional<Binding> get(String projectId, String repositoryNodeId) {
        String project = required(projectId, "projectId", 128);
        return find(required(repositoryNodeId, "repositoryNodeId", 255), false)
                .filter(binding -> project.equals(binding.projectId()));
    }

    @Override
    public TokenScope tokenScope(String projectId, String repositoryNodeId) {
        String project = required(projectId, "projectId", 128);
        String node = required(repositoryNodeId, "repositoryNodeId", 255);
        ScopeRow scope = jdbc.query("SELECT b.project_id,b.state_name AS binding_state,"
                                + "b.installation_id,r.repository_id,r.state_name AS repository_state,"
                                + "i.state_name AS installation_state FROM github_repository_binding b "
                                + "JOIN github_repository r ON r.host_name=b.host_name "
                                + "AND r.repository_node_id=b.repository_node_id "
                                + "JOIN github_installation i ON i.host_name=b.host_name "
                                + "AND i.installation_id=b.installation_id "
                                + "WHERE b.host_name=? AND b.repository_node_id=?",
                        (result, row) -> new ScopeRow(result.getString("project_id"),
                                result.getString("binding_state"), result.getLong("installation_id"),
                                result.getLong("repository_id"),
                                result.getString("repository_state"),
                                result.getString("installation_state")),
                        HOST, node).stream().findFirst().orElseThrow(
                                JdbcGitHubRepositoryManagement::notFound);
        if (!project.equals(scope.projectId())) throw notFound();
        if (!"ACTIVE".equals(scope.bindingState()) || !"ACTIVE".equals(scope.repositoryState())
                || !"ACTIVE".equals(scope.installationState())) {
            throw new GitHubAppException(409, "REPOSITORY_INACTIVE",
                    "repository binding or installation is inactive");
        }
        return new TokenScope(HOST, scope.installationId(), node, scope.repositoryId(), project);
    }

    private RepositoryRow requireActiveRepository(String node, long installationId) {
        RepositoryRow repository = jdbc.query("SELECT r.repository_id,r.installation_id,"
                                + "r.state_name AS repository_state,i.state_name AS installation_state "
                                + "FROM github_repository r JOIN github_installation i "
                                + "ON i.host_name=r.host_name AND i.installation_id=r.installation_id "
                                + "WHERE r.host_name=? AND r.repository_node_id=? FOR UPDATE",
                        (result, row) -> new RepositoryRow(result.getLong("repository_id"),
                                result.getLong("installation_id"),
                                result.getString("repository_state"),
                                result.getString("installation_state")),
                        HOST, node).stream().findFirst().orElseThrow(
                                JdbcGitHubRepositoryManagement::notFound);
        if (repository.installationId() != installationId
                || !"ACTIVE".equals(repository.repositoryState())
                || !"ACTIVE".equals(repository.installationState())) {
            throw new GitHubAppException(409, "REPOSITORY_INACTIVE",
                    "repository is not active in the requested installation");
        }
        return repository;
    }

    private Optional<Binding> find(String node, boolean lock) {
        String sql = "SELECT b.internal_id,b.host_name,b.repository_node_id,r.repository_id,"
                + "b.installation_id,b.project_id,b.state_name,b.version_number,b.created_at,"
                + "b.updated_at FROM github_repository_binding b JOIN github_repository r "
                + "ON r.host_name=b.host_name AND r.repository_node_id=b.repository_node_id "
                + "WHERE b.host_name=? AND b.repository_node_id=?" + (lock ? " FOR UPDATE" : "");
        return jdbc.query(sql, this::map, HOST, node).stream().findFirst();
    }

    private Binding map(ResultSet result, int row) throws SQLException {
        return new Binding(JdbcGitHubAuditPort.uuid(result.getBytes("internal_id")),
                result.getString("host_name"), result.getString("repository_node_id"),
                result.getLong("repository_id"), result.getLong("installation_id"),
                result.getString("project_id"), BindingState.valueOf(result.getString("state_name")),
                result.getLong("version_number"), result.getTimestamp("created_at").toInstant(),
                result.getTimestamp("updated_at").toInstant());
    }

    private static String summary(String node, long installationId, long version) {
        return "{\"repositoryNodeId\":\"" + node + "\",\"installationId\":" + installationId
                + ",\"version\":" + version + "}";
    }

    private static String required(String value, String field, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum) {
            throw invalid(field + " is required and must be at most " + maximum + " characters");
        }
        return value;
    }

    private static GitHubAppException invalid(String message) {
        return new GitHubAppException(400, "INVALID_REQUEST", message);
    }

    private static GitHubAppException notFound() {
        return new GitHubAppException(404, "RESOURCE_NOT_FOUND", "GitHub repository was not found");
    }

    private static GitHubAppException alreadyBound() {
        return new GitHubAppException(409, "REPOSITORY_ALREADY_BOUND",
                "GitHub repository is already bound to another project");
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }

    private record RepositoryRow(long repositoryId, long installationId,
                                 String repositoryState, String installationState) { }
    private record ScopeRow(String projectId, String bindingState, long installationId,
                            long repositoryId, String repositoryState,
                            String installationState) { }
}
