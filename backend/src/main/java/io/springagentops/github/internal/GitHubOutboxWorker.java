package io.springagentops.github.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.github.GitHubAppProperties;
import io.springagentops.github.GitHubEventAccepted;
import io.springagentops.github.GitHubEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class GitHubOutboxWorker {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final Clock clock;
    private final GitHubEventPublisher publisher;
    private final GitHubAppProperties properties;

    public GitHubOutboxWorker(JdbcTemplate jdbc, TransactionTemplate transactions,
                              ObjectMapper json, Clock clock, GitHubEventPublisher publisher,
                              GitHubAppProperties properties) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.clock = clock;
        this.publisher = publisher;
        this.properties = properties;
    }

    public int runOnce(int limit) {
        if (limit < 1 || limit > 1000) throw new IllegalArgumentException("invalid outbox limit");
        int published = 0;
        for (int index = 0; index < limit; index++) {
            Claimed claimed = claim().orElse(null);
            if (claimed == null) break;
            try {
                publisher.publish(read(claimed.payload()), claimed.deliveryId());
                complete(claimed, true, null);
                published++;
            } catch (RuntimeException failure) {
                complete(claimed, false, "PUBLISH_FAILED");
            }
        }
        return published;
    }

    private Optional<Claimed> claim() {
        return transactions.execute(status -> {
            Instant now = clock.instant();
            Claimed candidate = jdbc.query("SELECT internal_id,delivery_id,payload_json,attempt_count "
                            + "FROM github_outbox WHERE ((status_name='PENDING' AND next_attempt_at<=?) "
                            + "OR (status_name='CLAIMED' AND lease_until<?)) "
                            + "ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED",
                    (result, row) -> new Claimed(result.getBytes("internal_id"),
                            result.getString("delivery_id"), result.getString("payload_json"),
                            result.getInt("attempt_count") + 1),
                    timestamp(now), timestamp(now)).stream().findFirst().orElse(null);
            if (candidate == null) return Optional.empty();
            jdbc.update("UPDATE github_outbox SET status_name='CLAIMED',attempt_count=?,"
                            + "lease_until=?,updated_at=? WHERE internal_id=?",
                    candidate.attempt(), timestamp(now.plus(Duration.ofSeconds(30))),
                    timestamp(now), candidate.id());
            jdbc.update("UPDATE github_webhook_inbox SET status_name='CLAIMED',attempt_count=?,"
                            + "lease_until=?,updated_at=? WHERE delivery_id=?",
                    candidate.attempt(), timestamp(now.plus(Duration.ofSeconds(30))),
                    timestamp(now), candidate.deliveryId());
            return Optional.of(candidate);
        });
    }

    private void complete(Claimed claimed, boolean success, String errorCode) {
        transactions.executeWithoutResult(status -> {
            Instant now = clock.instant();
            if (success) {
                jdbc.update("UPDATE github_outbox SET status_name='PUBLISHED',lease_until=NULL,"
                                + "last_error_code=NULL,updated_at=? WHERE internal_id=?",
                        timestamp(now), claimed.id());
                jdbc.update("UPDATE github_webhook_inbox SET status_name='PUBLISHED',lease_until=NULL,"
                                + "last_error_code=NULL,updated_at=? WHERE delivery_id=?",
                        timestamp(now), claimed.deliveryId());
            } else {
                boolean dead = claimed.attempt() >= properties.outboxMaxAttempts();
                Instant next = now.plusSeconds(Math.min(60, 1L << Math.min(10, claimed.attempt())));
                jdbc.update("UPDATE github_outbox SET status_name=?,lease_until=NULL,next_attempt_at=?,"
                                + "last_error_code=?,updated_at=? WHERE internal_id=?",
                        dead ? "DEAD" : "PENDING", timestamp(next), errorCode, timestamp(now),
                        claimed.id());
                jdbc.update("UPDATE github_webhook_inbox SET status_name=?,lease_until=NULL,"
                                + "next_attempt_at=?,last_error_code=?,updated_at=? WHERE delivery_id=?",
                        dead ? "DEAD" : "PENDING", timestamp(next), errorCode, timestamp(now),
                        claimed.deliveryId());
            }
        });
    }

    private GitHubEventAccepted read(String payload) {
        try {
            return json.readValue(payload, GitHubEventAccepted.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored GitHub event is invalid", exception);
        }
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }

    private record Claimed(byte[] id, String deliveryId, String payload, int attempt) { }
}
