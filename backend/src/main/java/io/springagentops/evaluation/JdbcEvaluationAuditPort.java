package io.springagentops.evaluation;

import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcEvaluationAuditPort implements EvaluationAuditPort {
    private final JdbcTemplate jdbc;
    public JdbcEvaluationAuditPort(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void record(String projectId, String actorId, String action, String resourceType,
                       String resourceId, String summaryJson, Instant occurredAt) {
        jdbc.update("INSERT INTO evaluation_audit_event (internal_id, project_id, actor_id, action_name, "
                        + "resource_type, resource_id, summary_json, occurred_at) VALUES (?,?,?,?,?,?,?,?)",
                bytes(UUID.randomUUID()), projectId, actorId, action, resourceType, resourceId,
                summaryJson, Timestamp.from(occurredAt));
    }

    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }
}
