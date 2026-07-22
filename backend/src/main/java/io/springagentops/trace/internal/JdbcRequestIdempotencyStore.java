package io.springagentops.trace.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import io.springagentops.ingestion.IdempotencyPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Durable Project-scoped request reservation with database lease recovery. */
public final class JdbcRequestIdempotencyStore implements IdempotencyPort {

    private static final Duration MINIMUM_RETENTION = Duration.ofHours(24);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public JdbcRequestIdempotencyStore(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            Clock clock) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public Reservation reserve(
            String projectId,
            String idempotencyKey,
            String payloadDigest,
            Duration retention,
            Duration lease) {
        validate(projectId, idempotencyKey, retention, lease);
        byte[] digest = TraceStorageCodec.hex(payloadDigest, 32, "payloadDigest");
        LocalDateTime now = now();
        LocalDateTime leaseUntil = at(clock.instant().plus(lease));
        LocalDateTime expiresAt = at(clock.instant().plus(retention));
        byte[] token = TraceStorageCodec.uuid();
        Reservation reservation = transactions.execute(status -> {
            try {
                jdbc.update("INSERT INTO request_idempotency (internal_id, project_id, idempotency_key, "
                                + "payload_digest, status, reservation_token, lease_until, expires_at, "
                                + "created_at, updated_at) VALUES (?, ?, ?, ?, 'RESERVED', ?, ?, ?, ?, ?)",
                        TraceStorageCodec.uuid(), projectId, idempotencyKey, digest, token,
                        leaseUntil, expiresAt, now, now);
                return new Reserved(TraceStorageCodec.uuidString(token));
            }
            catch (DuplicateKeyException duplicate) {
                Entry existing = find(projectId, idempotencyKey);
                if (!Arrays.equals(existing.digest(), digest)) {
                    return new Conflict();
                }
                if ("COMPLETED".equals(existing.status()) && existing.expiresAt().isAfter(now)) {
                    return new Replay(existing.response());
                }
                if (!existing.expiresAt().isAfter(now)
                        || ("RESERVED".equals(existing.status()) && !existing.leaseUntil().isAfter(now))) {
                    int replaced = jdbc.update("UPDATE request_idempotency SET status = 'RESERVED', "
                                    + "reservation_token = ?, lease_until = ?, expires_at = ?, "
                                    + "response_status = NULL, response_content_type = NULL, "
                                    + "response_request_id = NULL, response_body = NULL, updated_at = ? "
                                    + "WHERE internal_id = ? AND reservation_token = ?",
                            token, leaseUntil, expiresAt, now,
                            existing.internalId(), existing.reservationToken());
                    if (replaced == 1) {
                        return new Reserved(TraceStorageCodec.uuidString(token));
                    }
                    existing = find(projectId, idempotencyKey);
                    if ("COMPLETED".equals(existing.status())) {
                        return new Replay(existing.response());
                    }
                }
                Entry pending = existing;
                return new Pending(CompletableFuture.supplyAsync(
                        () -> awaitCompletion(projectId, idempotencyKey, digest, pending.leaseUntil())));
            }
        });
        if (reservation == null) {
            throw new IllegalStateException("idempotency transaction returned no reservation");
        }
        return reservation;
    }

    @Override
    public void complete(String reservationId, StoredResponse response) {
        byte[] token = token(reservationId);
        int updated = jdbc.update("UPDATE request_idempotency SET status = 'COMPLETED', "
                        + "response_status = ?, response_content_type = ?, response_request_id = ?, "
                        + "response_body = ?, updated_at = ? WHERE reservation_token = ? AND status = 'RESERVED'",
                response.status(), response.contentType(), response.requestId(), response.body(), now(), token);
        if (updated != 1) {
            throw new IllegalStateException("reservation is absent or no longer owned");
        }
    }

    @Override
    public void abandon(String reservationId) {
        jdbc.update("UPDATE request_idempotency SET lease_until = ?, updated_at = ? "
                        + "WHERE reservation_token = ? AND status = 'RESERVED'",
                now(), now(), token(reservationId));
    }

    private StoredResponse awaitCompletion(
            String projectId,
            String key,
            byte[] digest,
            LocalDateTime originalLease) {
        while (now().isBefore(originalLease.plusSeconds(5))) {
            Entry current = find(projectId, key);
            if (!Arrays.equals(current.digest(), digest)) {
                throw new CompletionException(new IllegalStateException("idempotency payload changed"));
            }
            if ("COMPLETED".equals(current.status())) {
                return current.response();
            }
            if (!current.leaseUntil().isAfter(now())) {
                throw new CompletionException(new IllegalStateException("idempotency reservation expired"));
            }
            try {
                Thread.sleep(25);
            }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new CompletionException(exception);
            }
        }
        throw new CompletionException(new IllegalStateException("idempotency completion timed out"));
    }

    private Entry find(String projectId, String key) {
        List<Entry> rows = jdbc.query("SELECT internal_id, payload_digest, status, reservation_token, "
                        + "lease_until, expires_at, response_status, response_content_type, "
                        + "response_request_id, response_body FROM request_idempotency "
                        + "WHERE project_id = ? AND idempotency_key = ?",
                (result, row) -> new Entry(
                        result.getBytes("internal_id"),
                        result.getBytes("payload_digest"),
                        result.getString("status"),
                        result.getBytes("reservation_token"),
                        result.getObject("lease_until", LocalDateTime.class),
                        result.getObject("expires_at", LocalDateTime.class),
                        result.getObject("response_status") == null ? null : new StoredResponse(
                                result.getInt("response_status"),
                                result.getString("response_content_type"),
                                result.getString("response_request_id"),
                                result.getBytes("response_body"))),
                projectId, key);
        if (rows.size() != 1) {
            throw new IllegalStateException("idempotency row disappeared");
        }
        return rows.getFirst();
    }

    private LocalDateTime now() {
        return at(clock.instant());
    }

    private static LocalDateTime at(java.time.Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static byte[] token(String reservationId) {
        try {
            java.util.UUID uuid = java.util.UUID.fromString(reservationId);
            return java.nio.ByteBuffer.allocate(16)
                    .putLong(uuid.getMostSignificantBits())
                    .putLong(uuid.getLeastSignificantBits())
                    .array();
        }
        catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("invalid reservationId", exception);
        }
    }

    private static void validate(
            String projectId,
            String key,
            Duration retention,
            Duration lease) {
        if (projectId == null || projectId.isBlank() || projectId.length() > 128) {
            throw new IllegalArgumentException("valid projectId is required");
        }
        if (key == null || key.isBlank() || key.length() > 128) {
            throw new IllegalArgumentException("valid idempotencyKey is required");
        }
        if (retention == null || retention.compareTo(MINIMUM_RETENTION) < 0) {
            throw new IllegalArgumentException("idempotency retention must be at least 24 hours");
        }
        if (lease == null || lease.isZero() || lease.isNegative()) {
            throw new IllegalArgumentException("positive lease is required");
        }
    }

    private record Entry(
            byte[] internalId,
            byte[] digest,
            String status,
            byte[] reservationToken,
            LocalDateTime leaseUntil,
            LocalDateTime expiresAt,
            StoredResponse response) {
    }
}
