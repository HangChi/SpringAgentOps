package io.springagentops.github;

import java.time.Instant;
import java.util.Optional;

public interface GitHubWebhookStore {
    SaveResult save(Delivery delivery);

    enum SaveResult { SAVED, DUPLICATE }

    record Event(String name, String action, Optional<GitHubEventAccepted> summary) {
        public Event {
            summary = summary == null ? Optional.empty() : summary;
        }
    }

    record Delivery(String deliveryId, Event event, String payloadDigest,
                    String matchedSecretVersion, Instant receivedAt, Instant expiresAt) { }
}
