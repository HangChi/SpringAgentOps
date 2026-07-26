package io.springagentops.github.internal;

import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import io.springagentops.github.GitHubAuditPort;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcGitHubAuditPort implements GitHubAuditPort {
    private final JdbcTemplate jdbc;

    public JdbcGitHubAuditPort(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(String projectId, String actorId, String action, String resourceType,
                       String resourceId, String summaryJson, Instant occurredAt) {
        jdbc.update("INSERT INTO github_audit_event (internal_id,project_id,actor_id,action_name,"
                        + "resource_type,resource_id,summary_json,occurred_at) VALUES (?,?,?,?,?,?,?,?)",
                bytes(UUID.randomUUID()), projectId, actorId, action, resourceType, resourceId,
                summaryJson, Timestamp.from(occurredAt));
    }

    static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }

    static UUID uuid(byte[] value) {
        ByteBuffer buffer = ByteBuffer.wrap(value);
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}
