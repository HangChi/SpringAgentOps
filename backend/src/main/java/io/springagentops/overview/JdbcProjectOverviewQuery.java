package io.springagentops.overview;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.springagentops.overview.ProjectOverview.ActiveGate;
import io.springagentops.overview.ProjectOverview.CurrentBaseline;
import io.springagentops.overview.ProjectOverview.GitHubStatus;
import io.springagentops.overview.ProjectOverview.RecentRun;
import io.springagentops.overview.ProjectOverview.TraceMetrics;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public final class JdbcProjectOverviewQuery implements ProjectOverviewQuery {
    private static final int COLLECTION_LIMIT = 10;

    private final JdbcTemplate jdbc;

    public JdbcProjectOverviewQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ProjectOverview load(String projectSlug, Duration window, Instant asOf) {
        Instant from = asOf.minus(window);
        TraceMetrics traces = traceMetrics(projectSlug, from, asOf);
        return new ProjectOverview(window, traces, recentRuns(projectSlug), baselines(projectSlug),
                activeGates(projectSlug), github(projectSlug));
    }

    private TraceMetrics traceMetrics(String project, Instant from, Instant to) {
        Aggregate aggregate = jdbc.queryForObject(
                "SELECT COUNT(*) AS trace_count,"
                        + "COALESCE(SUM(CASE WHEN status_code='OK' THEN 1 ELSE 0 END),0) AS successful_count,"
                        + "COALESCE(SUM(CASE WHEN status_code='ERROR' THEN 1 ELSE 0 END),0) AS error_count,"
                        + "COALESCE(SUM(token_count),0) AS token_count,"
                        + "COALESCE(SUM(estimated_cost),0) AS estimated_cost "
                        + "FROM trace_record WHERE project_id=? AND started_at>=? AND started_at<?",
                (result, row) -> new Aggregate(
                        result.getLong("trace_count"), result.getLong("successful_count"),
                        result.getLong("error_count"), result.getLong("token_count"),
                        result.getBigDecimal("estimated_cost")),
                project, timestamp(from), timestamp(to));
        Aggregate value = aggregate == null ? new Aggregate(0, 0, 0, 0, BigDecimal.ZERO) : aggregate;
        List<Long> percentiles = jdbc.query(
                "SELECT duration_ms FROM (SELECT duration_ms,"
                        + "CUME_DIST() OVER (ORDER BY duration_ms) AS percentile FROM trace_record "
                        + "WHERE project_id=? AND started_at>=? AND started_at<? AND duration_ms IS NOT NULL) ranked "
                        + "WHERE percentile>=0.95 ORDER BY duration_ms LIMIT 1",
                (result, row) -> result.getLong("duration_ms"), project, timestamp(from), timestamp(to));
        BigDecimal successRate = value.traceCount() == 0 ? null
                : BigDecimal.valueOf(value.successfulCount() * 100)
                        .divide(BigDecimal.valueOf(value.traceCount()), 1, RoundingMode.HALF_UP);
        return new TraceMetrics(value.traceCount(), value.successfulCount(), value.errorCount(), successRate,
                percentiles.isEmpty() ? null : percentiles.getFirst(), value.tokenCount(),
                value.estimatedCost().setScale(8, RoundingMode.HALF_UP).toPlainString());
    }

    private List<RecentRun> recentRuns(String project) {
        return jdbc.query("SELECT r.internal_id,r.suite_id,s.suite_name,r.status_name,r.passed_count,"
                        + "r.failed_count,r.error_count,r.total_count,r.created_at,r.completed_at "
                        + "FROM evaluation_run r JOIN evaluation_suite s ON s.internal_id=r.suite_id "
                        + "AND s.project_id=r.project_id WHERE r.project_id=? "
                        + "ORDER BY r.created_at DESC LIMIT " + COLLECTION_LIMIT,
                (result, row) -> new RecentRun(uuid(result, "internal_id"), uuid(result, "suite_id"),
                        result.getString("suite_name"), result.getString("status_name"),
                        result.getInt("passed_count"), result.getInt("failed_count"),
                        result.getInt("error_count"), result.getInt("total_count"),
                        instant(result, "created_at"), instant(result, "completed_at")), project);
    }

    private List<CurrentBaseline> baselines(String project) {
        return jdbc.query("SELECT b.suite_id,s.suite_name,b.channel_name,b.run_id,b.updated_at "
                        + "FROM evaluation_baseline b JOIN evaluation_suite s ON s.internal_id=b.suite_id "
                        + "AND s.project_id=b.project_id WHERE b.project_id=? "
                        + "ORDER BY b.updated_at DESC LIMIT " + COLLECTION_LIMIT,
                (result, row) -> new CurrentBaseline(uuid(result, "suite_id"), result.getString("suite_name"),
                        result.getString("channel_name"), uuid(result, "run_id"),
                        instant(result, "updated_at")), project);
    }

    private List<ActiveGate> activeGates(String project) {
        return jdbc.query("SELECT g.internal_id,g.gate_name,g.active_version,g.updated_at "
                        + "FROM quality_gate g JOIN quality_gate_version v ON v.gate_id=g.internal_id "
                        + "AND v.version_number=g.active_version AND v.project_id=g.project_id "
                        + "WHERE g.project_id=? AND v.enabled=TRUE ORDER BY g.updated_at DESC LIMIT "
                        + COLLECTION_LIMIT,
                (result, row) -> new ActiveGate(uuid(result, "internal_id"), result.getString("gate_name"),
                        result.getLong("active_version"), instant(result, "updated_at")), project);
    }

    private GitHubStatus github(String project) {
        String bindingScope = "FROM github_repository_binding b "
                        + "JOIN github_repository r ON r.host_name=b.host_name "
                        + "AND r.repository_node_id=b.repository_node_id "
                        + "JOIN github_installation i ON i.host_name=b.host_name "
                        + "AND i.installation_id=b.installation_id WHERE b.project_id=? "
                        + "AND b.state_name='ACTIVE' AND r.state_name='ACTIVE' AND i.state_name='ACTIVE' ";
        Integer count = jdbc.queryForObject("SELECT COUNT(*) " + bindingScope, Integer.class, project);
        List<String> repositories = jdbc.query("SELECT r.full_name " + bindingScope
                        + "ORDER BY b.updated_at DESC LIMIT " + COLLECTION_LIMIT,
                (result, row) -> result.getString("full_name"), project);
        int activeCount = count == null ? 0 : count;
        return new GitHubStatus(activeCount > 0, activeCount, repositories);
    }

    private static UUID uuid(ResultSet result, String column) throws SQLException {
        ByteBuffer value = ByteBuffer.wrap(result.getBytes(column));
        return new UUID(value.getLong(), value.getLong());
    }

    private static Instant instant(ResultSet result, String column) throws SQLException {
        Timestamp value = result.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }

    private record Aggregate(long traceCount, long successfulCount, long errorCount,
                             long tokenCount, BigDecimal estimatedCost) {
    }
}
