package io.springagentops.trace;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Lease-based, resumable background-work boundary. */
public interface RetentionPort {

    Optional<ClaimedJob> claim(String workerId, Instant now, Duration lease);

    void complete(String jobId, String cursor, Instant completedAt);

    void fail(String jobId, String errorCode, Instant retryAt);

    record ClaimedJob(
            String jobId,
            String type,
            String projectId,
            String cursor,
            int attempt,
            Instant leaseUntil) {
    }
}
