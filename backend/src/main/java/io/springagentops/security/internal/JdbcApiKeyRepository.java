package io.springagentops.security.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.security.ApiKeyRepository;
import io.springagentops.security.StoredApiKey;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcApiKeyRepository implements ApiKeyRepository {

    private static final String COLUMNS =
            "internal_id, project_id, label_value, prefix_value, salt_value, hash_value, "
                    + "pepper_reference, created_at, expires_at, revoke_after, revoked_at, "
                    + "last_used_at, version_number";
    private final JdbcTemplate jdbc;

    public JdbcApiKeyRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void insert(StoredApiKey key) {
        jdbc.update("INSERT INTO security_api_key (" + COLUMNS + ") "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                JdbcSecurityIds.bytes(key.id()), JdbcSecurityIds.bytes(key.projectId()),
                key.label(), key.prefix(), key.salt(), key.hash(), key.pepperReference(),
                JdbcSecurityIds.timestamp(key.createdAt()),
                JdbcSecurityIds.timestamp(key.expiresAt()),
                JdbcSecurityIds.timestamp(key.revokeAfter()),
                JdbcSecurityIds.timestamp(key.revokedAt()),
                JdbcSecurityIds.timestamp(key.lastUsedAt()), key.version());
    }

    @Override
    public Optional<StoredApiKey> find(UUID id) {
        return one("SELECT " + COLUMNS + " FROM security_api_key WHERE internal_id = ?",
                JdbcSecurityIds.bytes(id));
    }

    @Override
    public Optional<StoredApiKey> findByPrefix(String prefix) {
        return one("SELECT " + COLUMNS + " FROM security_api_key WHERE prefix_value = ?",
                prefix);
    }

    @Override
    public void replace(StoredApiKey key, long expectedVersion) {
        int updated = jdbc.update(
                "UPDATE security_api_key SET expires_at = ?, revoke_after = ?, revoked_at = ?, "
                        + "last_used_at = ?, version_number = ? "
                        + "WHERE internal_id = ? AND project_id = ? AND version_number = ?",
                JdbcSecurityIds.timestamp(key.expiresAt()),
                JdbcSecurityIds.timestamp(key.revokeAfter()),
                JdbcSecurityIds.timestamp(key.revokedAt()),
                JdbcSecurityIds.timestamp(key.lastUsedAt()), key.version(),
                JdbcSecurityIds.bytes(key.id()), JdbcSecurityIds.bytes(key.projectId()),
                expectedVersion);
        if (updated != 1) {
            throw new IllegalStateException("API key is absent or stale");
        }
    }

    @Override
    public List<StoredApiKey> list(UUID projectId, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("limit must be between 1 and 100");
        return jdbc.query("SELECT " + COLUMNS + " FROM security_api_key WHERE project_id=? ORDER BY created_at DESC,internal_id DESC LIMIT ?",(result,row)->key(result),JdbcSecurityIds.bytes(projectId),limit);
    }

    private Optional<StoredApiKey> one(String sql, Object argument) {
        List<StoredApiKey> values = jdbc.query(sql, (result, row) -> key(result), argument);
        return values.stream().findFirst();
    }

    private static StoredApiKey key(ResultSet result) throws SQLException {
        return new StoredApiKey(
                JdbcSecurityIds.uuid(result.getBytes("internal_id")),
                JdbcSecurityIds.uuid(result.getBytes("project_id")),
                result.getString("label_value"),
                result.getString("prefix_value"),
                result.getString("salt_value"),
                result.getString("hash_value"),
                result.getString("pepper_reference"),
                instant(result, "created_at"),
                instant(result, "expires_at"),
                instant(result, "revoke_after"),
                instant(result, "revoked_at"),
                instant(result, "last_used_at"),
                result.getLong("version_number"));
    }

    private static java.time.Instant instant(ResultSet result, String column) throws SQLException {
        return JdbcSecurityIds.instant(result.getObject(column, LocalDateTime.class));
    }
}
