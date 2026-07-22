package io.springagentops.dataset.internal;

import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.dataset.DatasetException;
import io.springagentops.dataset.DatasetSnapshotPort;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcDatasetSnapshotPort implements DatasetSnapshotPort {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcDatasetSnapshotPort(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Snapshot loadPublished(String projectId, UUID versionId) {
        Version version = jdbc.query("SELECT internal_id, dataset_id, version_number FROM dataset_version "
                        + "WHERE project_id=? AND internal_id=? AND state_name='PUBLISHED'",
                (result, row) -> new Version(uuid(result, "internal_id"), uuid(result, "dataset_id"),
                        result.getInt("version_number")), projectId, bytes(versionId))
                .stream().findFirst()
                .orElseThrow(() -> new DatasetException(404, "DATASET_VERSION_NOT_FOUND",
                        "published dataset version was not found"));
        List<TestCase> cases = jdbc.query("SELECT case_id, case_name, input_json, expected_output_json, "
                        + "expected_output_present, metadata_json, tags_json, enabled_flag "
                        + "FROM dataset_test_case WHERE version_id=? ORDER BY case_id",
                this::testCase, bytes(version.id()));
        return new Snapshot(version.id(), version.datasetId(), version.number(), cases);
    }

    private TestCase testCase(ResultSet result, int row) throws SQLException {
        return new TestCase(result.getString("case_id"), result.getString("case_name"),
                read(result.getString("input_json")), nullable(result.getString("expected_output_json")),
                result.getBoolean("expected_output_present"), read(result.getString("metadata_json")),
                strings(result.getString("tags_json")), result.getBoolean("enabled_flag"));
    }

    private JsonNode read(String value) {
        try {
            return json.readTree(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored dataset JSON is invalid", exception);
        }
    }

    private JsonNode nullable(String value) { return value == null ? null : read(value); }

    private List<String> strings(String value) {
        JsonNode node = read(value);
        return java.util.stream.StreamSupport.stream(node.spliterator(), false)
                .map(JsonNode::asText).toList();
    }

    private static byte[] bytes(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits()).array();
    }

    private static UUID uuid(ResultSet result, String column) throws SQLException {
        ByteBuffer value = ByteBuffer.wrap(result.getBytes(column));
        return new UUID(value.getLong(), value.getLong());
    }

    private record Version(UUID id, UUID datasetId, int number) { }
}
