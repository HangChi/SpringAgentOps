package io.springagentops.security.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.security.CapturePolicyRepository;
import io.springagentops.security.CapturePolicyVersion;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcCapturePolicyRepository implements CapturePolicyRepository {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcCapturePolicyRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.json = Objects.requireNonNull(json, "json");
    }

    @Override
    public long nextVersion(UUID projectId) {
        Long value = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version_number), 0) + 1 "
                        + "FROM security_capture_policy_version WHERE project_id = ?",
                Long.class, JdbcSecurityIds.bytes(projectId));
        return value == null ? 1 : value;
    }

    @Override
    public void insert(CapturePolicyVersion policy) {
        jdbc.update("INSERT INTO security_capture_policy_version "
                        + "(internal_id, project_id, version_number, capture_enabled, "
                        + "fixed_keys_json, regexes_json, created_at, created_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                JdbcSecurityIds.bytes(policy.id()), JdbcSecurityIds.bytes(policy.projectId()),
                policy.version(), policy.captureEnabled(), write(policy.fixedKeys()),
                write(policy.regexes()), JdbcSecurityIds.timestamp(policy.createdAt()),
                policy.createdBy());
    }

    @Override
    public Optional<CapturePolicyVersion> current(UUID projectId) {
        List<CapturePolicyVersion> values = jdbc.query(
                "SELECT internal_id, project_id, version_number, capture_enabled, "
                        + "fixed_keys_json, regexes_json, created_at, created_by "
                        + "FROM security_capture_policy_version WHERE project_id = ? "
                        + "ORDER BY version_number DESC LIMIT 1",
                (result, row) -> policy(result),
                JdbcSecurityIds.bytes(projectId));
        return values.stream().findFirst();
    }

    @Override public List<CapturePolicyVersion> list(UUID projectId,int limit){if(limit<1||limit>100)throw new IllegalArgumentException("limit must be between 1 and 100");return jdbc.query("SELECT internal_id,project_id,version_number,capture_enabled,fixed_keys_json,regexes_json,created_at,created_by FROM security_capture_policy_version WHERE project_id=? ORDER BY version_number DESC LIMIT ?",(result,row)->policy(result),JdbcSecurityIds.bytes(projectId),limit);}

    private CapturePolicyVersion policy(ResultSet result) throws SQLException {
        return new CapturePolicyVersion(
                JdbcSecurityIds.uuid(result.getBytes("internal_id")),
                JdbcSecurityIds.uuid(result.getBytes("project_id")),
                result.getLong("version_number"),
                result.getBoolean("capture_enabled"),
                read(result.getString("fixed_keys_json")),
                read(result.getString("regexes_json")),
                JdbcSecurityIds.instant(result.getObject("created_at", LocalDateTime.class)),
                result.getString("created_by"));
    }

    private String write(List<String> values) {
        try {
            return json.writeValueAsString(values);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Policy rules could not be serialized", exception);
        }
    }

    private List<String> read(String value) {
        try {
            return json.readValue(value, STRINGS);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored policy rules are invalid", exception);
        }
    }
}
