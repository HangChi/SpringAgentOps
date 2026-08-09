package io.springagentops.dataset.internal;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.io.InputStream;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.dataset.DatasetAuditPort;
import io.springagentops.dataset.DatasetException;
import io.springagentops.dataset.DatasetJsonlCodec;
import io.springagentops.dataset.DatasetManagement;
import io.springagentops.dataset.DatasetVersionReferencePort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcDatasetManagement implements DatasetManagement {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final DatasetJsonlCodec codec;
    private final Clock clock;
    private final DatasetVersionReferencePort references;
    private final DatasetAuditPort audit;

    public JdbcDatasetManagement(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ObjectMapper json,
            DatasetJsonlCodec codec,
            Clock clock,
            DatasetVersionReferencePort references,
            DatasetAuditPort audit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.codec = codec;
        this.clock = clock;
        this.references = references;
        this.audit = audit;
    }

    @Override
    public DatasetSummary create(String projectId, String actorId, CreateDataset command) {
        String name = name(command.name());
        String description = description(command.description());
        return transactions.execute(status -> {
            UUID id = UUID.randomUUID();
            Instant now = clock.instant();
            jdbc.update("INSERT INTO dataset_record (internal_id, project_id, dataset_name, description_text, "
                            + "status_name, next_version_number, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, 'ACTIVE', 1, ?, ?)",
                    bytes(id), scope(projectId), name, description, timestamp(now), timestamp(now));
            DatasetSummary created = new DatasetSummary(
                    id, projectId, name, description, DatasetStatus.ACTIVE, 0, now, now);
            audit(projectId, actorId, "DATASET_CREATED", "DATASET", id.toString(),
                    "{}", datasetSummary(created));
            return created;
        });
    }

    @Override
    public DatasetPage list(String projectId, DatasetFilters filters) {
        String project = scope(projectId);
        DatasetFilters bounded = filters == null
                ? new DatasetFilters(null, DatasetStatus.ACTIVE, 100, null) : filters;
        DatasetCursor cursor = decodeCursor(bounded.cursor(), project, bounded);
        StringBuilder sql = new StringBuilder("SELECT internal_id, project_id, dataset_name, "
                + "description_text, status_name, next_version_number, created_at, updated_at "
                + "FROM dataset_record WHERE project_id = ?");
        List<Object> parameters = new ArrayList<>();
        parameters.add(project);
        if (bounded.query() != null) {
            sql.append(" AND (LOCATE(LOWER(?), LOWER(dataset_name)) > 0 "
                    + "OR LOCATE(LOWER(?), LOWER(COALESCE(description_text, ''))) > 0)");
            parameters.add(bounded.query());
            parameters.add(bounded.query());
        }
        if (bounded.status() != null) {
            sql.append(" AND status_name = ?");
            parameters.add(bounded.status().name());
        }
        if (cursor != null) {
            sql.append(" AND (updated_at < ? OR (updated_at = ? AND internal_id < ?))");
            parameters.add(timestamp(cursor.updatedAt()));
            parameters.add(timestamp(cursor.updatedAt()));
            parameters.add(bytes(cursor.id()));
        }
        sql.append(" ORDER BY updated_at DESC, internal_id DESC LIMIT ?");
        parameters.add(bounded.limit() + 1);
        List<DatasetSummary> rows = jdbc.query(sql.toString(),
                (result, row) -> dataset(result), parameters.toArray());
        boolean hasNext = rows.size() > bounded.limit();
        List<DatasetSummary> items = hasNext
                ? List.copyOf(rows.subList(0, bounded.limit())) : List.copyOf(rows);
        String next = hasNext ? encodeCursor(items.getLast(), project, bounded) : null;
        return new DatasetPage(items, next);
    }

    @Override
    public Optional<DatasetSummary> find(String projectId, UUID datasetId) {
        return jdbc.query("SELECT internal_id, project_id, dataset_name, description_text, status_name, "
                        + "next_version_number, created_at, updated_at FROM dataset_record "
                        + "WHERE project_id = ? AND internal_id = ?",
                (result, row) -> dataset(result), scope(projectId), bytes(datasetId)).stream().findFirst();
    }

    @Override
    public DatasetSummary update(
            String projectId, String actorId, UUID datasetId, UpdateDataset command) {
        String newName = name(command.name());
        String newDescription = description(command.description());
        return transactions.execute(status -> {
            DatasetSummary before = requireDataset(projectId, datasetId, true);
            requireActive(before);
            Instant now = clock.instant();
            jdbc.update("UPDATE dataset_record SET dataset_name = ?, description_text = ?, updated_at = ? "
                            + "WHERE project_id = ? AND internal_id = ?",
                    newName, newDescription, timestamp(now), projectId, bytes(datasetId));
            DatasetSummary after = new DatasetSummary(
                    before.id(), before.projectId(), newName, newDescription, before.status(),
                    before.latestVersion(), before.createdAt(), now);
            audit(projectId, actorId, "DATASET_UPDATED", "DATASET", datasetId.toString(),
                    datasetSummary(before), datasetSummary(after));
            return after;
        });
    }

    @Override
    public DatasetSummary archive(String projectId, String actorId, UUID datasetId) {
        return transactions.execute(status -> {
            DatasetSummary before = requireDataset(projectId, datasetId, true);
            if (before.status() == DatasetStatus.ARCHIVED) {
                return before;
            }
            Instant now = clock.instant();
            jdbc.update("UPDATE dataset_record SET status_name = 'ARCHIVED', updated_at = ? "
                            + "WHERE project_id = ? AND internal_id = ?",
                    timestamp(now), projectId, bytes(datasetId));
            DatasetSummary after = new DatasetSummary(
                    before.id(), before.projectId(), before.name(), before.description(),
                    DatasetStatus.ARCHIVED, before.latestVersion(), before.createdAt(), now);
            audit(projectId, actorId, "DATASET_ARCHIVED", "DATASET", datasetId.toString(),
                    datasetSummary(before), datasetSummary(after));
            return after;
        });
    }

    @Override
    public DatasetSummary copy(
            String projectId, String actorId, UUID sourceDatasetId, CopyDataset command) {
        String targetName = name(command.name());
        String targetDescription = description(command.description());
        return transactions.execute(status -> {
            requireDataset(projectId, sourceDatasetId, true);
            VersionRow source = command.sourceVersion() == null
                    ? latestPublished(projectId, sourceDatasetId)
                    : requireVersion(projectId, sourceDatasetId, command.sourceVersion(), false);
            if (source.state() != VersionState.PUBLISHED) {
                throw conflict("SOURCE_VERSION_NOT_PUBLISHED", "source version must be published");
            }
            List<DatasetJsonlCodec.TestCase> cases = readCases(source.id());
            UUID targetDatasetId = UUID.randomUUID();
            UUID targetVersionId = UUID.randomUUID();
            Instant now = clock.instant();
            jdbc.update("INSERT INTO dataset_record (internal_id, project_id, dataset_name, description_text, "
                            + "status_name, next_version_number, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, 'ACTIVE', 2, ?, ?)",
                    bytes(targetDatasetId), projectId, targetName, targetDescription,
                    timestamp(now), timestamp(now));
            jdbc.update("INSERT INTO dataset_version (internal_id, dataset_id, project_id, version_number, "
                            + "state_name, case_count, import_key, content_digest, created_at, published_at) "
                            + "VALUES (?, ?, ?, 1, 'PUBLISHED', ?, NULL, ?, ?, ?)",
                    bytes(targetVersionId), bytes(targetDatasetId), projectId, cases.size(),
                    digest(codec.export(cases)), timestamp(now), timestamp(now));
            insertCases(targetVersionId, cases);
            DatasetSummary result = new DatasetSummary(
                    targetDatasetId, projectId, targetName, targetDescription,
                    DatasetStatus.ACTIVE, 1, now, now);
            audit(projectId, actorId, "DATASET_COPIED", "DATASET", targetDatasetId.toString(), "{}",
                    safe(Map.of("status", "ACTIVE", "latestVersion", 1,
                            "sourceDatasetId", sourceDatasetId.toString(),
                            "sourceVersion", source.number(), "caseCount", cases.size())));
            return result;
        });
    }

    @Override
    public Version importVersion(
            String projectId, String actorId, UUID datasetId, String importKey, InputStream jsonl) {
        String key = required(importKey, "import key", 128);
        DatasetJsonlCodec.ParseResult parsed = parse(jsonl);
        return transactions.execute(status -> {
            DatasetSummary dataset = requireDataset(projectId, datasetId, true);
            requireActive(dataset);
            Optional<VersionRow> existing = findImport(projectId, datasetId, key);
            if (existing.isPresent()) {
                return replay(existing.get(), parsed.digest());
            }
            int number = dataset.latestVersion() + 1;
            UUID versionId = UUID.randomUUID();
            Instant now = clock.instant();
            try {
                jdbc.update("INSERT INTO dataset_version (internal_id, dataset_id, project_id, version_number, "
                                + "state_name, case_count, import_key, content_digest, created_at, published_at) "
                                + "VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?, NULL)",
                        bytes(versionId), bytes(datasetId), projectId, number, parsed.cases().size(),
                        key, parsed.digest(), timestamp(now));
            }
            catch (DuplicateKeyException exception) {
                VersionRow raced = findImport(projectId, datasetId, key).orElseThrow(() -> exception);
                return replay(raced, parsed.digest());
            }
            insertCases(versionId, parsed.cases());
            jdbc.update("UPDATE dataset_record SET next_version_number = ?, updated_at = ? "
                            + "WHERE project_id = ? AND internal_id = ?",
                    number + 1, timestamp(now), projectId, bytes(datasetId));
            Version created = new Version(versionId, datasetId, number, VersionState.DRAFT,
                    parsed.cases().size(), now, null);
            audit(projectId, actorId, "DATASET_VERSION_IMPORTED", "DATASET_VERSION",
                    versionId.toString(), "{}",
                    versionSummary(created));
            return created;
        });
    }

    @Override
    public Version replaceDraft(
            String projectId, String actorId, UUID datasetId, int versionNumber, InputStream jsonl) {
        DatasetJsonlCodec.ParseResult parsed = parse(jsonl);
        return transactions.execute(status -> {
            VersionRow before = requireVersion(projectId, datasetId, versionNumber, true);
            if (before.state() == VersionState.PUBLISHED) {
                throw conflict("VERSION_IMMUTABLE", "published versions are immutable");
            }
            if (references.isReferenced(projectId, before.id())) {
                throw conflict("VERSION_REFERENCED", "referenced versions cannot be modified");
            }
            jdbc.update("DELETE FROM dataset_test_case WHERE version_id = ?", bytes(before.id()));
            insertCases(before.id(), parsed.cases());
            jdbc.update("UPDATE dataset_version SET case_count = ?, content_digest = ? WHERE internal_id = ?",
                    parsed.cases().size(), parsed.digest(), bytes(before.id()));
            Version after = new Version(before.id(), datasetId, before.number(), before.state(),
                    parsed.cases().size(), before.createdAt(), before.publishedAt());
            audit(projectId, actorId, "DATASET_VERSION_REPLACED", "DATASET_VERSION",
                    before.id().toString(),
                    versionSummary(before.version(datasetId)), versionSummary(after));
            return after;
        });
    }

    @Override
    public Version publish(String projectId, String actorId, UUID datasetId, int versionNumber) {
        return transactions.execute(status -> {
            VersionRow before = requireVersion(projectId, datasetId, versionNumber, true);
            if (before.state() == VersionState.PUBLISHED) {
                return before.version(datasetId);
            }
            Instant publishedAt = clock.instant();
            jdbc.update("UPDATE dataset_version SET state_name = 'PUBLISHED', published_at = ? "
                            + "WHERE internal_id = ? AND state_name = 'DRAFT'",
                    timestamp(publishedAt), bytes(before.id()));
            Version after = new Version(before.id(), datasetId, before.number(), VersionState.PUBLISHED,
                    before.caseCount(), before.createdAt(), publishedAt);
            audit(projectId, actorId, "DATASET_VERSION_PUBLISHED", "DATASET_VERSION",
                    before.id().toString(),
                    versionSummary(before.version(datasetId)), versionSummary(after));
            return after;
        });
    }

    @Override
    public List<Version> listVersions(String projectId, UUID datasetId) {
        requireDataset(projectId, datasetId, false);
        return jdbc.query("SELECT internal_id, version_number, state_name, case_count, content_digest, "
                        + "created_at, published_at FROM dataset_version "
                        + "WHERE project_id = ? AND dataset_id = ? ORDER BY version_number",
                (result, row) -> version(result).version(datasetId), projectId, bytes(datasetId));
    }

    @Override
    public byte[] exportVersion(String projectId, UUID datasetId, int versionNumber) {
        VersionRow version = requireVersion(projectId, datasetId, versionNumber, false);
        return codec.export(readCases(version.id()));
    }

    private DatasetJsonlCodec.ParseResult parse(InputStream payload) {
        DatasetJsonlCodec.ParseResult parsed = codec.parse(payload);
        if (!parsed.valid()) {
            throw new DatasetException(400, "INVALID_JSONL", "JSONL validation failed",
                    parsed.errors(), parsed.totalErrors());
        }
        return parsed;
    }

    private Version replay(VersionRow existing, byte[] digest) {
        if (!java.util.Arrays.equals(existing.digest(), digest)) {
            throw conflict("IDEMPOTENCY_CONFLICT", "import key was already used with another payload");
        }
        return existing.version(existing.datasetId());
    }

    private Optional<VersionRow> findImport(String projectId, UUID datasetId, String key) {
        return jdbc.query("SELECT internal_id, dataset_id, version_number, state_name, case_count, "
                        + "content_digest, created_at, published_at FROM dataset_version "
                        + "WHERE project_id = ? AND dataset_id = ? AND import_key = ?",
                (result, row) -> version(result), projectId, bytes(datasetId), key).stream().findFirst();
    }

    private DatasetSummary requireDataset(String projectId, UUID datasetId, boolean lock) {
        String suffix = lock ? " FOR UPDATE" : "";
        return jdbc.query("SELECT internal_id, project_id, dataset_name, description_text, status_name, "
                        + "next_version_number, created_at, updated_at FROM dataset_record "
                        + "WHERE project_id = ? AND internal_id = ?" + suffix,
                (result, row) -> dataset(result), scope(projectId), bytes(datasetId)).stream().findFirst()
                .orElseThrow(JdbcDatasetManagement::notFound);
    }

    private VersionRow requireVersion(
            String projectId, UUID datasetId, int versionNumber, boolean lock) {
        String suffix = lock ? " FOR UPDATE" : "";
        return jdbc.query("SELECT internal_id, dataset_id, version_number, state_name, case_count, "
                        + "content_digest, created_at, published_at FROM dataset_version "
                        + "WHERE project_id = ? AND dataset_id = ? AND version_number = ?" + suffix,
                (result, row) -> version(result), scope(projectId), bytes(datasetId), versionNumber)
                .stream().findFirst().orElseThrow(JdbcDatasetManagement::notFound);
    }

    private VersionRow latestPublished(String projectId, UUID datasetId) {
        return jdbc.query("SELECT internal_id, dataset_id, version_number, state_name, case_count, "
                        + "content_digest, created_at, published_at FROM dataset_version "
                        + "WHERE project_id = ? AND dataset_id = ? AND state_name = 'PUBLISHED' "
                        + "ORDER BY version_number DESC LIMIT 1",
                (result, row) -> version(result), projectId, bytes(datasetId)).stream().findFirst()
                .orElseThrow(() -> conflict("PUBLISHED_VERSION_NOT_FOUND", "dataset has no published version"));
    }

    private void insertCases(UUID versionId, List<DatasetJsonlCodec.TestCase> cases) {
        if (cases.isEmpty()) {
            return;
        }
        List<Object[]> rows = new ArrayList<>(cases.size());
        int ordinal = 0;
        for (DatasetJsonlCodec.TestCase testCase : cases) {
            rows.add(new Object[] {
                    bytes(UUID.randomUUID()), bytes(versionId), testCase.id(), ordinal++, testCase.name(),
                    encode(testCase.input()),
                    testCase.expectedOutput() == null ? null : encode(testCase.expectedOutput()),
                    testCase.expectedOutput() != null,
                    encode(testCase.metadata()), encode(testCase.tags()), testCase.enabled()
            });
        }
        jdbc.batchUpdate("INSERT INTO dataset_test_case (internal_id, version_id, case_id, ordinal_number, "
                + "case_name, input_json, expected_output_json, expected_output_present, metadata_json, "
                + "tags_json, enabled_flag) VALUES (?, ?, ?, ?, ?, CAST(? AS JSON), CAST(? AS JSON), ?, "
                + "CAST(? AS JSON), CAST(? AS JSON), ?)", rows);
    }

    private List<DatasetJsonlCodec.TestCase> readCases(UUID versionId) {
        return jdbc.query("SELECT case_id, case_name, input_json, expected_output_json, "
                        + "expected_output_present, metadata_json, tags_json, enabled_flag "
                        + "FROM dataset_test_case WHERE version_id = ? ORDER BY case_id",
                (result, row) -> new DatasetJsonlCodec.TestCase(
                        result.getString("case_id"), result.getString("case_name"),
                        decode(result.getString("input_json")),
                        result.getBoolean("expected_output_present")
                                ? decode(result.getString("expected_output_json")) : null,
                        decode(result.getString("metadata_json")),
                        decodeTags(result.getString("tags_json")),
                        result.getBoolean("enabled_flag")),
                bytes(versionId));
    }

    private DatasetSummary dataset(ResultSet result) throws SQLException {
        return new DatasetSummary(
                uuid(result.getBytes("internal_id")), result.getString("project_id"),
                result.getString("dataset_name"), result.getString("description_text"),
                DatasetStatus.valueOf(result.getString("status_name")),
                result.getInt("next_version_number") - 1,
                result.getTimestamp("created_at").toInstant(), result.getTimestamp("updated_at").toInstant());
    }

    private VersionRow version(ResultSet result) throws SQLException {
        Timestamp published = result.getTimestamp("published_at");
        byte[] datasetBytes;
        try {
            datasetBytes = result.getBytes("dataset_id");
        }
        catch (SQLException ignored) {
            datasetBytes = null;
        }
        return new VersionRow(
                uuid(result.getBytes("internal_id")),
                datasetBytes == null ? null : uuid(datasetBytes),
                result.getInt("version_number"), VersionState.valueOf(result.getString("state_name")),
                result.getInt("case_count"), result.getBytes("content_digest"),
                result.getTimestamp("created_at").toInstant(),
                published == null ? null : published.toInstant());
    }

    private void audit(
            String projectId,
            String actorId,
            String action,
            String type,
            String resourceId,
            String before,
            String after) {
        audit.append(new DatasetAuditPort.Event(
                UUID.randomUUID(), scope(projectId), actor(actorId), action,
                type, resourceId, before, after, clock.instant()));
    }

    private String datasetSummary(DatasetSummary dataset) {
        return safe(Map.of(
                "name", dataset.name(),
                "status", dataset.status().name(),
                "latestVersion", dataset.latestVersion()));
    }

    private String versionSummary(Version version) {
        return safe(Map.of(
                "number", version.number(),
                "state", version.state().name(),
                "caseCount", version.caseCount()));
    }

    private String safe(Object value) {
        try {
            return json.writeValueAsString(value);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private JsonNode decode(String value) {
        try {
            return json.readTree(value);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored dataset JSON is invalid", exception);
        }
    }

    private List<String> decodeTags(String value) {
        try {
            return json.readerForListOf(String.class).readValue(value);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored dataset tags are invalid", exception);
        }
    }

    private static void requireActive(DatasetSummary dataset) {
        if (dataset.status() != DatasetStatus.ACTIVE) {
            throw conflict("DATASET_ARCHIVED", "archived datasets are read-only");
        }
    }

    private static String name(String value) {
        return required(value, "name", 256);
    }

    private static String description(String value) {
        if (value == null) {
            return null;
        }
        if (value.length() > 4_000) {
            throw new DatasetException(400, "INVALID_REQUEST", "description is too long");
        }
        return value;
    }

    private static String actor(String value) {
        return required(value, "actor", 128);
    }

    private static String scope(String value) {
        return required(value, "projectId", 128);
    }

    private static String required(String value, String field, int maximum) {
        if (value == null || value.isBlank()) {
            throw new DatasetException(400, "INVALID_REQUEST", field + " is required");
        }
        if (value.length() > maximum) {
            throw new DatasetException(400, "INVALID_REQUEST", field + " is too long");
        }
        return value.trim();
    }

    private static DatasetException conflict(String code, String message) {
        return new DatasetException(409, code, message);
    }

    private static DatasetException notFound() {
        return new DatasetException(404, "RESOURCE_NOT_FOUND", "Dataset resource was not found");
    }

    private static byte[] digest(byte[] value) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest(value);
        }
        catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String encodeCursor(DatasetSummary item, String project, DatasetFilters filters) {
        ByteBuffer value = ByteBuffer.allocate(36)
                .putLong(filterFingerprint(project, filters))
                .putLong(item.updatedAt().getEpochSecond())
                .putInt(item.updatedAt().getNano())
                .putLong(item.id().getMostSignificantBits())
                .putLong(item.id().getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.array());
    }

    private static DatasetCursor decodeCursor(String encoded, String project, DatasetFilters filters) {
        if (encoded == null) {
            return null;
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(encoded);
            if (bytes.length != 36) {
                throw new IllegalArgumentException("invalid length");
            }
            ByteBuffer value = ByteBuffer.wrap(bytes);
            if (value.getLong() != filterFingerprint(project, filters)) {
                throw new IllegalArgumentException("cursor does not match filters");
            }
            Instant updatedAt = Instant.ofEpochSecond(value.getLong(), value.getInt());
            return new DatasetCursor(updatedAt, new UUID(value.getLong(), value.getLong()));
        }
        catch (RuntimeException exception) {
            throw new DatasetException(400, "INVALID_CURSOR", "cursor is invalid for this query");
        }
    }

    private static long filterFingerprint(String project, DatasetFilters filters) {
        String value = project + "\n" + (filters.query() == null ? "" : filters.query()) + "\n"
                + (filters.status() == null ? "*" : filters.status().name());
        try {
            return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8))).getLong();
        }
        catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16)
                .putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }

    private static UUID uuid(byte[] value) {
        ByteBuffer buffer = ByteBuffer.wrap(value);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }

    private record VersionRow(
            UUID id,
            UUID datasetId,
            int number,
            VersionState state,
            int caseCount,
            byte[] digest,
            Instant createdAt,
            Instant publishedAt) {
        private Version version(UUID owner) {
            return new Version(id, owner, number, state, caseCount, createdAt, publishedAt);
        }
    }

    private record DatasetCursor(Instant updatedAt, UUID id) { }
}
