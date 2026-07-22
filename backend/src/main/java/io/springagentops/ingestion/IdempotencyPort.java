package io.springagentops.ingestion;

import java.time.Duration;
import java.util.concurrent.CompletionStage;

/** Atomic request-level reservation and replay boundary, implemented by Trace Storage. */
public interface IdempotencyPort {

    Reservation reserve(
            String projectId,
            String idempotencyKey,
            String payloadDigest,
            Duration retention,
            Duration lease);

    void complete(String reservationId, StoredResponse response);

    void abandon(String reservationId);

    sealed interface Reservation permits Reserved, Replay, Conflict, Pending {
    }

    record Reserved(String reservationId) implements Reservation {
    }

    record Replay(StoredResponse response) implements Reservation {
    }

    record Conflict() implements Reservation {
    }

    record Pending(CompletionStage<StoredResponse> response) implements Reservation {
    }

    record StoredResponse(
            int status,
            String contentType,
            String requestId,
            byte[] body) {
        public StoredResponse {
            body = body.clone();
        }

        @Override
        public byte[] body() {
            return body.clone();
        }
    }
}
