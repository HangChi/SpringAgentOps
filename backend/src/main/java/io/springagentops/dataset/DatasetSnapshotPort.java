package io.springagentops.dataset;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/** Published, immutable dataset view exposed to execution modules. */
@FunctionalInterface
public interface DatasetSnapshotPort {

    Snapshot loadPublished(String projectId, UUID versionId);

    record Snapshot(UUID versionId, UUID datasetId, int versionNumber, List<TestCase> cases) {
        public Snapshot { cases = List.copyOf(cases); }
    }

    record TestCase(
            String id,
            String name,
            JsonNode input,
            JsonNode expectedOutput,
            boolean expectedOutputPresent,
            JsonNode metadata,
            List<String> tags,
            boolean enabled) {
        public TestCase { tags = List.copyOf(tags); }
    }
}
