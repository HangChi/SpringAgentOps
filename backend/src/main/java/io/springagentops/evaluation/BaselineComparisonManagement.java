package io.springagentops.evaluation;

import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface BaselineComparisonManagement {
    Baseline setBaseline(String projectId, String actorId, UUID suiteId, String channel,
                         UUID runId, long expectedVersion);
    Optional<Baseline> getBaseline(String projectId, UUID suiteId, String channel);
    Comparison compare(String projectId, String actorId, String idempotencyKey, CreateComparison command);
    Optional<Comparison> getComparison(String projectId, UUID comparisonId);
    ComparisonPage listComparisons(String projectId, int limit, String cursor);

    record Baseline(String projectId, UUID suiteId, String channel, UUID runId,
                    long version, Instant updatedAt) { }
    record CreateComparison(UUID suiteId, String channel, UUID candidateRunId) { }
    record Comparison(UUID id, String projectId, UUID suiteId, String channel,
                      UUID baselineRunId, UUID candidateRunId, UUID datasetVersionId,
                      String algorithmVersion, ComparisonEngine.Result result,
                      String digest, Instant createdAt) { }
    record ComparisonSummary(UUID id, String projectId, UUID suiteId, String channel,
                             UUID baselineRunId, UUID candidateRunId, String classification,
                             Instant createdAt) { }
    record ComparisonPage(List<ComparisonSummary> items, String nextCursor) {
        public ComparisonPage { items = List.copyOf(items); }
    }
}
