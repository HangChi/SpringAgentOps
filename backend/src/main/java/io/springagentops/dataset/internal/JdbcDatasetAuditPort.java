package io.springagentops.dataset.internal;

import java.nio.ByteBuffer;
import java.util.UUID;

import io.springagentops.dataset.DatasetAuditPort;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcDatasetAuditPort implements DatasetAuditPort {

    private final JdbcTemplate jdbc;

    public JdbcDatasetAuditPort(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(Event event) {
        jdbc.update("INSERT INTO dataset_audit_event (internal_id, project_id, actor_id, action_name, "
                        + "resource_type, resource_id, before_summary, after_summary, occurred_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, CAST(? AS JSON), CAST(? AS JSON), ?)",
                bytes(event.id()), event.projectId(), event.actorId(), event.action(),
                event.resourceType(), event.resourceId(), event.beforeSummary(), event.afterSummary(),
                java.sql.Timestamp.from(event.occurredAt()));
    }

    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16)
                .putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }
}
