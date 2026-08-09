package io.springagentops.github;

import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class GitHubConsoleQuery {
    private final JdbcTemplate jdbc;
    public GitHubConsoleQuery(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<InstallationSummary> installations(int limit) {
        return jdbc.query("SELECT installation_id,account_login,state_name,updated_at FROM github_installation ORDER BY updated_at DESC LIMIT ?",
                (r,n)->new InstallationSummary(r.getLong(1),r.getString(2),r.getString(3),r.getTimestamp(4).toInstant()), bounded(limit));
    }
    public List<RepositorySummary> repositories(String projectId, int limit) {
        return jdbc.query("SELECT r.repository_node_id,r.repository_id,r.installation_id,r.full_name,r.state_name,"
                        + "b.state_name AS binding_state,b.version_number,c.suite_id,c.suite_name,c.baseline_channel,c.gate_id,c.gate_version,c.enabled,c.version_number AS config_version "
                        + "FROM github_repository r LEFT JOIN github_repository_binding b ON b.host_name=r.host_name AND b.repository_node_id=r.repository_node_id "
                        + "LEFT JOIN pr_check_configuration c ON c.repository_node_id=r.repository_node_id "
                        + "WHERE b.project_id=? OR b.project_id IS NULL ORDER BY r.updated_at DESC LIMIT ?",
                this::repository, projectId, bounded(limit));
    }
    public List<CheckSummary> checks(String projectId, int limit) {
        return jdbc.query("SELECT internal_id,repository_full_name,pull_request_number,status_name,conclusion_name,updated_at FROM pr_check_execution WHERE project_id=? ORDER BY updated_at DESC LIMIT ?",
                (r,n)->new CheckSummary(uuid(r,"internal_id"),r.getString("repository_full_name"),r.getLong("pull_request_number"),r.getString("status_name"),r.getString("conclusion_name"),r.getTimestamp("updated_at").toInstant()), projectId,bounded(limit));
    }
    private RepositorySummary repository(ResultSet r,int n)throws SQLException{return new RepositorySummary(r.getString("repository_node_id"),r.getLong("repository_id"),r.getLong("installation_id"),r.getString("full_name"),r.getString("state_name"),r.getString("binding_state"),nullableLong(r,"version_number"),nullableUuid(r,"suite_id"),r.getString("suite_name"),r.getString("baseline_channel"),nullableUuid(r,"gate_id"),nullableLong(r,"gate_version"),r.getObject("enabled",Boolean.class),nullableLong(r,"config_version"));}
    private static int bounded(int value){if(value<1||value>100)throw new GitHubAppException(400,"INVALID_LIMIT","limit must be between 1 and 100");return value;}
    private static Long nullableLong(ResultSet r,String c)throws SQLException{long v=r.getLong(c);return r.wasNull()?null:v;}
    private static UUID nullableUuid(ResultSet r,String c)throws SQLException{byte[]v=r.getBytes(c);return v==null?null:uuid(v);}
    private static UUID uuid(ResultSet r,String c)throws SQLException{return uuid(r.getBytes(c));}
    private static UUID uuid(byte[]v){ByteBuffer b=ByteBuffer.wrap(v);return new UUID(b.getLong(),b.getLong());}
    public record InstallationSummary(long installationId,String accountLogin,String state,Instant updatedAt){}
    public record RepositorySummary(String repositoryNodeId,long repositoryId,long installationId,String fullName,String state,String bindingState,Long bindingVersion,UUID suiteId,String suiteName,String baselineChannel,UUID gateId,Long gateVersion,Boolean enabled,Long configVersion){}
    public record CheckSummary(UUID id,String repositoryFullName,long pullRequestNumber,String status,String conclusion,Instant updatedAt){}
}
