package io.springagentops.github;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

@FunctionalInterface
public interface GitHubInstallationTokenClient {
    Response create(Request request);

    record Request(long installationId, long repositoryId, Map<String, String> permissions) {
        public Request {
            if (installationId < 1 || repositoryId < 1) {
                throw new IllegalArgumentException("installationId and repositoryId must be positive");
            }
            permissions = Map.copyOf(new TreeMap<>(permissions));
        }
    }

    record Response(String token, Instant expiresAt) {
        public Response {
            if (token == null || token.isBlank() || expiresAt == null) {
                throw new IllegalArgumentException("token and expiresAt are required");
            }
        }

        @Override
        public String toString() {
            return "Response[token=[REDACTED], expiresAt=" + expiresAt + "]";
        }
    }
}
