package io.springagentops.github.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.github.GitHubAppException;
import io.springagentops.github.GitHubEventAccepted;
import io.springagentops.github.GitHubWebhookStore;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcGitHubWebhookStore implements GitHubWebhookStore {
    private static final String HOST = "github.com";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final Clock clock;

    public JdbcGitHubWebhookStore(JdbcTemplate jdbc, TransactionTemplate transactions,
                                  ObjectMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public SaveResult save(Delivery delivery) {
        try {
            return transactions.execute(status -> {
                Instant now = delivery.receivedAt();
                boolean accepted = delivery.event().summary().isPresent();
                jdbc.update("INSERT INTO github_webhook_delivery (delivery_id,event_name,action_name,"
                                + "payload_digest,matched_secret_version,status_name,received_at,expires_at)"
                                + " VALUES (?,?,?,?,?,?,?,?)",
                        delivery.deliveryId(), delivery.event().name(), delivery.event().action(),
                        delivery.payloadDigest(), delivery.matchedSecretVersion(),
                        accepted ? "ACCEPTED" : "IGNORED", timestamp(now),
                        timestamp(delivery.expiresAt()));
                if (accepted) {
                    GitHubEventAccepted event = delivery.event().summary().orElseThrow();
                    applyLifecycle(event, now);
                    String payload = write(event);
                    jdbc.update("INSERT INTO github_webhook_inbox (delivery_id,minimal_payload_json,"
                                    + "status_name,attempt_count,lease_until,next_attempt_at,last_error_code,"
                                    + "created_at,updated_at) VALUES (?,?,'PENDING',0,NULL,?,NULL,?,?)",
                            delivery.deliveryId(), payload, timestamp(now), timestamp(now),
                            timestamp(now));
                    jdbc.update("INSERT INTO github_outbox (internal_id,delivery_id,event_type,payload_json,"
                                    + "status_name,attempt_count,lease_until,next_attempt_at,last_error_code,"
                                    + "created_at,updated_at) VALUES (?,?,?,?,'PENDING',0,NULL,?,NULL,?,?)",
                            JdbcGitHubAuditPort.bytes(UUID.randomUUID()), delivery.deliveryId(),
                            event.eventType(), payload, timestamp(now), timestamp(now), timestamp(now));
                }
                return SaveResult.SAVED;
            });
        } catch (DuplicateKeyException duplicate) {
            return SaveResult.DUPLICATE;
        }
    }

    public int purgeExpired(int limit) {
        if (limit < 1 || limit > 10_000) throw new IllegalArgumentException("invalid purge limit");
        return transactions.execute(status -> {
            List<String> ids = jdbc.query("SELECT delivery_id FROM github_webhook_delivery "
                            + "WHERE expires_at<? AND status_name IN ('IGNORED','ACCEPTED') "
                            + "ORDER BY expires_at LIMIT ? FOR UPDATE SKIP LOCKED",
                    (result, row) -> result.getString(1), timestamp(clock.instant()), limit);
            int deleted = 0;
            for (String id : ids) {
                Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM github_outbox "
                        + "WHERE delivery_id=? AND status_name NOT IN ('PUBLISHED','DEAD')",
                        Integer.class, id);
                if (open != null && open > 0) continue;
                jdbc.update("DELETE FROM github_outbox WHERE delivery_id=?", id);
                jdbc.update("DELETE FROM github_webhook_inbox WHERE delivery_id=?", id);
                deleted += jdbc.update("DELETE FROM github_webhook_delivery WHERE delivery_id=?", id);
            }
            return deleted;
        });
    }

    private void applyLifecycle(GitHubEventAccepted event, Instant now) {
        switch (event.event()) {
            case "installation" -> installation(event, now);
            case "installation_repositories" -> repositories(event, now);
            default -> requireActiveInstallation(event.installationId());
        }
    }

    private void installation(GitHubEventAccepted event, Instant now) {
        String state = switch (event.action()) {
            case "suspend" -> "SUSPENDED";
            case "deleted" -> "REMOVED";
            default -> "ACTIVE";
        };
        jdbc.update("INSERT INTO github_installation (host_name,installation_id,account_node_id,"
                        + "account_login,state_name,permissions_json,repository_selection,created_at,"
                        + "updated_at) VALUES (?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                        + "account_node_id=COALESCE(VALUES(account_node_id),account_node_id),"
                        + "account_login=COALESCE(VALUES(account_login),account_login),"
                        + "state_name=IF(state_name='REMOVED','REMOVED',VALUES(state_name)),"
                        + "permissions_json=IF(JSON_LENGTH(VALUES(permissions_json))=0,"
                        + "permissions_json,VALUES(permissions_json)),"
                        + "repository_selection=COALESCE(VALUES(repository_selection),repository_selection),"
                        + "updated_at=VALUES(updated_at)",
                HOST, event.installationId(), event.accountNodeId(), event.accountLogin(), state,
                write(event.permissions()), event.repositorySelection(), timestamp(now), timestamp(now));
        if ("SUSPENDED".equals(state) || "REMOVED".equals(state)) {
            jdbc.update("UPDATE github_repository_binding SET state_name='DISABLED',"
                            + "version_number=version_number+1,updated_at=? "
                            + "WHERE host_name=? AND installation_id=? AND state_name='ACTIVE'",
                    timestamp(now), HOST, event.installationId());
        }
        if ("REMOVED".equals(state)) {
            jdbc.update("UPDATE github_repository SET state_name='REMOVED',updated_at=? "
                            + "WHERE host_name=? AND installation_id=?",
                    timestamp(now), HOST, event.installationId());
        }
        if ("ACTIVE".equals(state) && !event.repositories().isEmpty()) {
            repositories(event, now);
        }
    }

    private void repositories(GitHubEventAccepted event, Instant now) {
        requireActiveInstallation(event.installationId());
        String state = "removed".equals(event.action()) ? "REMOVED" : "ACTIVE";
        for (GitHubEventAccepted.Repository repository : event.repositories()) {
            jdbc.update("INSERT INTO github_repository (host_name,repository_node_id,repository_id,"
                            + "installation_id,full_name,state_name,created_at,updated_at)"
                            + " VALUES (?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                            + "repository_id=VALUES(repository_id),installation_id=VALUES(installation_id),"
                            + "full_name=VALUES(full_name),state_name=VALUES(state_name),"
                            + "updated_at=VALUES(updated_at)",
                    HOST, repository.nodeId(), repository.databaseId(), event.installationId(),
                    repository.fullName(), state, timestamp(now), timestamp(now));
            if ("REMOVED".equals(state)) {
                jdbc.update("UPDATE github_repository_binding SET state_name='DISABLED',"
                                + "version_number=version_number+1,updated_at=? "
                                + "WHERE host_name=? AND repository_node_id=? AND state_name='ACTIVE'",
                        timestamp(now), HOST, repository.nodeId());
            }
        }
    }

    private void requireActiveInstallation(long installationId) {
        String state = jdbc.query("SELECT state_name FROM github_installation "
                        + "WHERE host_name=? AND installation_id=?",
                result -> result.next() ? result.getString(1) : null, HOST, installationId);
        if (!"ACTIVE".equals(state)) {
            throw new GitHubAppException(409, "INSTALLATION_INACTIVE",
                    "GitHub installation is missing, suspended, or removed");
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("safe GitHub event is not serializable", exception);
        }
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }
}
