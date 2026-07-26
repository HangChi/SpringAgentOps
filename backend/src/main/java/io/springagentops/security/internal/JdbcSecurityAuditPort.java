package io.springagentops.security.internal;

import java.util.Objects;

import io.springagentops.security.AuditEvent;
import io.springagentops.security.AuditPort;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcSecurityAuditPort implements AuditPort {

    private final JdbcTemplate jdbc;

    public JdbcSecurityAuditPort(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void append(AuditEvent event) {
        jdbc.update("INSERT INTO security_audit_record "
                        + "(internal_id, actor_id, occurred_at, project_id, action_name, "
                        + "target_value, summary_digest) VALUES (?, ?, ?, ?, ?, ?, ?)",
                JdbcSecurityIds.bytes(event.id()), event.actorId(),
                JdbcSecurityIds.timestamp(event.occurredAt()),
                event.projectId() == null ? null : JdbcSecurityIds.bytes(event.projectId()),
                event.action(), event.target(), event.summary());
    }
}
