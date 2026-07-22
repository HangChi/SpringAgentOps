package io.springagentops.evaluation.internal;

import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import io.springagentops.evaluation.EvaluationOutputStore;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcEvaluationOutputStore implements EvaluationOutputStore {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public JdbcEvaluationOutputStore(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    @Override
    public String store(String projectId, UUID runId, String caseId, String attemptKey,
                        String mediaType, byte[] payload) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO evaluation_output (internal_id,project_id,run_id,case_id,attempt_key,media_type,"
                        + "payload_bytes,created_at) VALUES (?,?,?,?,?,?,?,?)",
                bytes(id), projectId, bytes(runId), caseId, attemptKey, mediaType, payload,
                Timestamp.from(clock.instant()));
        return "evaluation-output://" + id;
    }

    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }
}
