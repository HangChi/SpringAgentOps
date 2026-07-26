package io.springagentops.github;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

@FunctionalInterface
public interface GitHubWebhookSecretProvider {
    SecretSet current();

    record Secret(String keyVersion, byte[] value) {
        public Secret {
            if (keyVersion == null || keyVersion.isBlank()) {
                throw new IllegalArgumentException("keyVersion is required");
            }
            Objects.requireNonNull(value, "secret value is required");
            if (value.length < 16) {
                throw new IllegalArgumentException("webhook secret must contain at least 16 bytes");
            }
            value = Arrays.copyOf(value, value.length);
        }

        @Override
        public byte[] value() {
            return Arrays.copyOf(value, value.length);
        }

        @Override
        public String toString() {
            return "Secret[keyVersion=" + keyVersion + ", value=[REDACTED]]";
        }
    }

    record PreviousSecret(Secret secret, Instant acceptUntil) {
        public PreviousSecret {
            Objects.requireNonNull(secret, "previous secret is required");
            Objects.requireNonNull(acceptUntil, "previous secret expiry is required");
        }
    }

    record SecretSet(Secret active, Optional<PreviousSecret> previous) {
        public SecretSet {
            Objects.requireNonNull(active, "active secret is required");
            previous = previous == null ? Optional.empty() : previous;
        }
    }
}
