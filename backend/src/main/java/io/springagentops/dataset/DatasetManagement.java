package io.springagentops.dataset;

import java.time.Instant;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetManagement {

    DatasetSummary create(String projectId, String actorId, CreateDataset command);

    DatasetPage list(String projectId, DatasetFilters filters);

    default List<DatasetSummary> list(String projectId, boolean includeArchived) {
        return list(projectId, new DatasetFilters(
                null, includeArchived ? null : DatasetStatus.ACTIVE, 100, null)).items();
    }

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

    record DatasetFilters(String query, DatasetStatus status, int limit, String cursor) {
        public DatasetFilters {
            query = query == null || query.isBlank() ? null : query.trim();
            cursor = cursor == null || cursor.isBlank() ? null : cursor.trim();
            if (query != null && query.length() > 256) {
                throw new DatasetException(400, "INVALID_QUERY", "query is too long");
            }
            if (limit < 1 || limit > 100) {
                throw new DatasetException(400, "INVALID_QUERY", "limit must be between 1 and 100");
            }
            if (cursor != null && cursor.length() > 4096) {
                throw new DatasetException(400, "INVALID_CURSOR", "cursor is too long");
            }
        }
    }

    record DatasetPage(List<DatasetSummary> items, String nextCursor) {
        public DatasetPage { items = List.copyOf(items); }
    }
}
