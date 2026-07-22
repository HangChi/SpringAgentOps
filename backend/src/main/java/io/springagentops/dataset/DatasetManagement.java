package io.springagentops.dataset;

import java.time.Instant;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetManagement {

    DatasetSummary create(String projectId, String actorId, CreateDataset command);

    List<DatasetSummary> list(String projectId, boolean includeArchived);

    Optional<DatasetSummary> find(String projectId, UUID datasetId);

    DatasetSummary update(String projectId, String actorId, UUID datasetId, UpdateDataset command);

    DatasetSummary archive(String projectId, String actorId, UUID datasetId);

    DatasetSummary copy(String projectId, String actorId, UUID sourceDatasetId, CopyDataset command);

    Version importVersion(
            String projectId, String actorId, UUID datasetId, String importKey, InputStream jsonl);

    default Version importVersion(
            String projectId, String actorId, UUID datasetId, String importKey, byte[] jsonl) {
        return importVersion(projectId, actorId, datasetId, importKey, new ByteArrayInputStream(jsonl));
    }

    Version replaceDraft(
            String projectId, String actorId, UUID datasetId, int versionNumber, InputStream jsonl);

    default Version replaceDraft(
            String projectId, String actorId, UUID datasetId, int versionNumber, byte[] jsonl) {
        return replaceDraft(projectId, actorId, datasetId, versionNumber, new ByteArrayInputStream(jsonl));
    }

    Version publish(String projectId, String actorId, UUID datasetId, int versionNumber);

    List<Version> listVersions(String projectId, UUID datasetId);

    byte[] exportVersion(String projectId, UUID datasetId, int versionNumber);

    enum DatasetStatus { ACTIVE, ARCHIVED }
    enum VersionState { DRAFT, PUBLISHED }

    record CreateDataset(String name, String description) { }
    record UpdateDataset(String name, String description) { }
    record CopyDataset(String name, String description, Integer sourceVersion) { }
    record DatasetSummary(
            UUID id,
            String projectId,
            String name,
            String description,
            DatasetStatus status,
            int latestVersion,
            Instant createdAt,
            Instant updatedAt) { }
    record Version(
            UUID id,
            UUID datasetId,
            int number,
            VersionState state,
            int caseCount,
            Instant createdAt,
            Instant publishedAt) { }
    record DatasetList(List<DatasetSummary> items) {
        public DatasetList { items = List.copyOf(items); }
    }
}
