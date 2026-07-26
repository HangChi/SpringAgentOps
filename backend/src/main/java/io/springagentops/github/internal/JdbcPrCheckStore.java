package io.springagentops.github.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.github.PrCheckConfiguration;
import io.springagentops.github.PrCheckExecution;
import io.springagentops.github.PrCheckStore;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcPrCheckStore implements PrCheckStore {
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() { };
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;

    public JdbcPrCheckStore(
            JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
    }

    @Override
    public void saveConfiguration(PrCheckConfiguration configuration) {
        Instant now = Instant.now();
        jdbc.update("INSERT INTO pr_check_configuration (internal_id,project_id,"
                        + "repository_node_id,suite_id,suite_name,base_branch,include_paths_json,"
                        + "exclude_paths_json,baseline_channel,gate_id,gate_version,enabled,"
                        + "version_number,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                        + "ON DUPLICATE KEY UPDATE project_id=VALUES(project_id),"
                        + "suite_id=VALUES(suite_id),suite_name=VALUES(suite_name),"
                        + "base_branch=VALUES(base_branch),include_paths_json=VALUES(include_paths_json),"
                        + "exclude_paths_json=VALUES(exclude_paths_json),"
                        + "baseline_channel=VALUES(baseline_channel),gate_id=VALUES(gate_id),"
                        + "gate_version=VALUES(gate_version),enabled=VALUES(enabled),"
                        + "version_number=VALUES(version_number),updated_at=VALUES(updated_at)",
                bytes(configuration.id()), configuration.projectId(),
                configuration.repositoryNodeId(), bytes(configuration.suiteId()),
                configuration.suiteName(), configuration.baseBranch(),
                write(configuration.includePaths()), write(configuration.excludePaths()),
                configuration.baselineChannel(), bytes(configuration.gateId()),
                configuration.gateVersion(), configuration.enabled(), configuration.version(),
                timestamp(now), timestamp(now));
    }

    @Override
    public Optional<PrCheckConfiguration> configuration(String repositoryNodeId) {
        return jdbc.query("SELECT * FROM pr_check_configuration WHERE repository_node_id=?",
                (result, row) -> configuration(result), repositoryNodeId).stream().findFirst();
    }

    @Override
    public Reservation reserve(
            PrCheckConfiguration configuration, String deliveryId, String repositoryFullName,
            long pullRequestNumber, String headSha, boolean rerequest, Instant now) {
        return transactions.execute(status -> {
            Optional<PrCheckExecution> delivered = byDelivery(deliveryId);
            if (delivered.isPresent()) return new Reservation(delivered.get(), false);
            Optional<PrCheckExecution> existing = rerequest ? Optional.empty()
                    : findAttempt(configuration, pullRequestNumber, headSha, 1);
            if (existing.isPresent()) {
                link(deliveryId, existing.get().id(), now);
                return new Reservation(existing.get(), false);
            }
            int attempt = rerequest
                    ? jdbc.queryForObject("SELECT COALESCE(MAX(attempt_number),0)+1 "
                                    + "FROM pr_check_execution WHERE repository_node_id=? "
                                    + "AND pull_request_number=? AND head_sha=? AND suite_id=? "
                                    + "AND config_version=? FOR UPDATE",
                            Integer.class, configuration.repositoryNodeId(), pullRequestNumber,
                            headSha, bytes(configuration.suiteId()), configuration.version())
                    : 1;
            UUID id = UUID.randomUUID();
            try {
                jdbc.update("INSERT INTO pr_check_execution (internal_id,configuration_id,"
                                + "project_id,repository_node_id,repository_full_name,"
                                + "pull_request_number,head_sha,suite_id,suite_name,config_version,"
                                + "baseline_channel,"
                                + "gate_id,gate_version,attempt_number,status_name,check_run_id,"
                                + "evaluation_run_id,conclusion_name,last_published_state,lease_until,"
                                + "next_attempt_at,created_at,updated_at) "
                                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,'RECEIVED',NULL,NULL,NULL,NULL,"
                                + "NULL,?,?,?)",
                        bytes(id), bytes(configuration.id()), configuration.projectId(),
                        configuration.repositoryNodeId(), repositoryFullName, pullRequestNumber,
                        headSha, bytes(configuration.suiteId()), configuration.suiteName(),
                        configuration.version(), configuration.baselineChannel(),
                        bytes(configuration.gateId()),
                        configuration.gateVersion(), attempt, timestamp(now), timestamp(now),
                        timestamp(now));
                link(deliveryId, id, now);
                return new Reservation(get(id).orElseThrow(), true);
            } catch (DuplicateKeyException race) {
                PrCheckExecution winner = byDelivery(deliveryId)
                        .or(() -> findAttempt(configuration, pullRequestNumber, headSha, attempt))
                        .orElseThrow(() -> race);
                linkIfMissing(deliveryId, winner.id(), now);
                return new Reservation(winner, false);
            }
        });
    }

    @Override
    public Optional<PrCheckExecution> get(UUID executionId) {
        return jdbc.query("SELECT * FROM pr_check_execution WHERE internal_id=?",
                (result, row) -> execution(result), bytes(executionId)).stream().findFirst();
    }

    @Override
    public Optional<PrCheckExecution> findByCheckRunId(long checkRunId) {
        return jdbc.query("SELECT * FROM pr_check_execution WHERE check_run_id=?",
                (result, row) -> execution(result), checkRunId).stream().findFirst();
    }

    @Override
    public List<PrCheckExecution> active(
            String repositoryNodeId, long pullRequestNumber, UUID suiteId) {
        return jdbc.query("SELECT * FROM pr_check_execution WHERE repository_node_id=? "
                        + "AND pull_request_number=? AND suite_id=? "
                        + "AND status_name IN ('RECEIVED','FILTERING','QUEUED','RUNNING')",
                (result, row) -> execution(result), repositoryNodeId, pullRequestNumber,
                bytes(suiteId));
    }

    @Override
    public List<PrCheckExecution> claimRecoverable(
            int limit, Instant now, Instant leaseUntil) {
        if (limit < 1 || limit > 1000) {
            throw new IllegalArgumentException("recovery limit must be between 1 and 1000");
        }
        return transactions.execute(status -> {
            List<PrCheckExecution> claimed = jdbc.query(
                    "SELECT * FROM pr_check_execution WHERE status_name IN ('QUEUED','RUNNING') "
                            + "AND next_attempt_at<=? AND (lease_until IS NULL OR lease_until<?) "
                            + "ORDER BY updated_at LIMIT ? FOR UPDATE SKIP LOCKED",
                    (result, row) -> execution(result), timestamp(now), timestamp(now), limit);
            claimed.forEach(item -> jdbc.update(
                    "UPDATE pr_check_execution SET lease_until=? WHERE internal_id=?",
                    timestamp(leaseUntil), bytes(item.id())));
            return List.copyOf(claimed);
        });
    }

    @Override
    public void save(PrCheckExecution execution) {
        jdbc.update("UPDATE pr_check_execution SET status_name=?,check_run_id=?,"
                        + "evaluation_run_id=?,conclusion_name=?,last_published_state=?,"
                        + "lease_until=NULL,next_attempt_at=?,updated_at=? WHERE internal_id=?",
                execution.status().name(), execution.checkRunId(),
                nullableBytes(execution.evaluationRunId()),
                execution.conclusion() == null ? null : execution.conclusion().name(),
                execution.lastPublishedState(),
                timestamp(execution.updatedAt().plusSeconds(5)), timestamp(execution.updatedAt()),
                bytes(execution.id()));
    }

    private Optional<PrCheckExecution> byDelivery(String deliveryId) {
        return jdbc.query("SELECT e.* FROM pr_check_execution e JOIN pr_check_delivery d "
                        + "ON d.execution_id=e.internal_id WHERE d.delivery_id=?",
                (result, row) -> execution(result), deliveryId).stream().findFirst();
    }

    private Optional<PrCheckExecution> findAttempt(
            PrCheckConfiguration configuration, long pullRequestNumber,
            String headSha, int attempt) {
        return jdbc.query("SELECT * FROM pr_check_execution WHERE repository_node_id=? "
                        + "AND pull_request_number=? AND head_sha=? AND suite_id=? "
                        + "AND config_version=? AND attempt_number=?",
                (result, row) -> execution(result), configuration.repositoryNodeId(),
                pullRequestNumber, headSha, bytes(configuration.suiteId()),
                configuration.version(), attempt).stream().findFirst();
    }

    private void link(String deliveryId, UUID executionId, Instant now) {
        jdbc.update("INSERT INTO pr_check_delivery (delivery_id,execution_id,created_at) "
                + "VALUES (?,?,?)", deliveryId, bytes(executionId), timestamp(now));
    }

    private void linkIfMissing(String deliveryId, UUID executionId, Instant now) {
        try {
            link(deliveryId, executionId, now);
        } catch (DuplicateKeyException ignored) {
            // Another transaction linked this delivery to the same winning execution.
        }
    }

    private PrCheckConfiguration configuration(ResultSet result) throws SQLException {
        return new PrCheckConfiguration(
                uuid(result.getBytes("internal_id")), result.getString("project_id"),
                result.getString("repository_node_id"), uuid(result.getBytes("suite_id")),
                result.getString("suite_name"), result.getString("base_branch"),
                read(result.getString("include_paths_json")),
                read(result.getString("exclude_paths_json")),
                result.getString("baseline_channel"), uuid(result.getBytes("gate_id")),
                result.getLong("gate_version"), result.getBoolean("enabled"),
                result.getLong("version_number"));
    }

    private static PrCheckExecution execution(ResultSet result) throws SQLException {
        byte[] evaluation = result.getBytes("evaluation_run_id");
        String conclusion = result.getString("conclusion_name");
        return new PrCheckExecution(
                uuid(result.getBytes("internal_id")),
                uuid(result.getBytes("configuration_id")), result.getString("project_id"),
                result.getString("repository_node_id"),
                result.getString("repository_full_name"),
                result.getLong("pull_request_number"), result.getString("head_sha"),
                uuid(result.getBytes("suite_id")), result.getString("suite_name"),
                result.getString("baseline_channel"), result.getLong("config_version"),
                uuid(result.getBytes("gate_id")),
                result.getLong("gate_version"), result.getInt("attempt_number"),
                PrCheckExecution.Status.valueOf(result.getString("status_name")),
                (Long) result.getObject("check_run_id"),
                evaluation == null ? null : uuid(evaluation),
                conclusion == null ? null : PrCheckExecution.Conclusion.valueOf(conclusion),
                result.getString("last_published_state"),
                result.getTimestamp("created_at").toInstant(),
                result.getTimestamp("updated_at").toInstant());
    }

    private String write(List<String> value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("path rules are not serializable", exception);
        }
    }

    private List<String> read(String value) {
        try {
            return json.readValue(value, STRINGS);
        } catch (Exception exception) {
            throw new IllegalStateException("stored path rules are invalid", exception);
        }
    }

    private static byte[] bytes(UUID value) {
        return JdbcGitHubAuditPort.bytes(value);
    }

    private static byte[] nullableBytes(UUID value) {
        return value == null ? null : bytes(value);
    }

    private static UUID uuid(byte[] value) {
        return JdbcGitHubAuditPort.uuid(value);
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }
}
