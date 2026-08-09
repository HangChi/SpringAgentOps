package io.springagentops.overview;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

public record ProjectOverview(
        @JsonFormat(shape = JsonFormat.Shape.STRING) Duration window,
        TraceMetrics traceMetrics,
        List<RecentRun> recentRuns,
        List<CurrentBaseline> baselines,
        List<ActiveGate> activeGates,
        GitHubStatus github) {

    public ProjectOverview {
        recentRuns = List.copyOf(recentRuns);
        baselines = List.copyOf(baselines);
        activeGates = List.copyOf(activeGates);
    }

    public record TraceMetrics(
            long traceCount,
            long successfulCount,
            long errorCount,
            BigDecimal successRate,
            Long p95DurationMs,
            long tokenCount,
            String estimatedCost) {
    }

    public record RecentRun(
            UUID id,
            UUID suiteId,
            String suiteName,
            String status,
            int passedCount,
            int failedCount,
            int errorCount,
            int totalCount,
            Instant createdAt,
            Instant completedAt) {
    }

    public record CurrentBaseline(
            UUID suiteId,
            String suiteName,
            String channel,
            UUID runId,
            Instant updatedAt) {
    }

    public record ActiveGate(UUID id, String name, long version, Instant updatedAt) {
    }

    public record GitHubStatus(boolean connected, int activeRepositoryCount, List<String> repositories) {
        public GitHubStatus {
            repositories = List.copyOf(repositories);
        }
    }
}
