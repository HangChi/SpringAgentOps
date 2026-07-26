package io.springagentops.github;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

public final class GitHubInstallationTokenProvider {
    private static final Map<String, String> REVIEWED_PERMISSIONS = Map.of(
            "metadata", "read",
            "pull_requests", "read",
            "checks", "write");

    private final GitHubRepositoryManagement repositories;
    private final GitHubInstallationTokenClient client;
    private final Clock clock;
    private final Duration refreshSkew;
    private final Map<CacheKey, GitHubInstallationToken> cache = new HashMap<>();

    public GitHubInstallationTokenProvider(GitHubRepositoryManagement repositories,
                                           GitHubInstallationTokenClient client,
                                           Clock clock,
                                           Duration refreshSkew) {
        this.repositories = repositories;
        this.client = client;
        this.clock = clock;
        this.refreshSkew = refreshSkew;
    }

    public synchronized GitHubInstallationToken tokenFor(
            String projectId, String repositoryNodeId, Map<String, String> permissions) {
        Map<String, String> scopePermissions = reviewed(permissions);
        GitHubRepositoryManagement.TokenScope scope =
                repositories.tokenScope(projectId, repositoryNodeId);
        CacheKey key = new CacheKey(scope.installationId(), scope.repositoryId(), scopePermissions);
        Instant refreshAt = clock.instant().plus(refreshSkew);
        GitHubInstallationToken cached = cache.get(key);
        if (cached != null && cached.expiresAt().isAfter(refreshAt)) {
            return cached;
        }
        GitHubInstallationTokenClient.Response response = client.create(
                new GitHubInstallationTokenClient.Request(
                        scope.installationId(), scope.repositoryId(), scopePermissions));
        if (!response.expiresAt().isAfter(refreshAt)) {
            throw new GitHubAppException(502, "GITHUB_TOKEN_INVALID",
                    "GitHub returned an already expired installation token");
        }
        GitHubInstallationToken token =
                new GitHubInstallationToken(response.token(), response.expiresAt());
        cache.put(key, token);
        return token;
    }

    private static Map<String, String> reviewed(Map<String, String> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            throw new GitHubAppException(400, "GITHUB_PERMISSION_NOT_ALLOWED",
                    "at least one reviewed GitHub permission is required");
        }
        TreeMap<String, String> result = new TreeMap<>(permissions);
        boolean allowed = result.entrySet().stream()
                .allMatch(entry -> entry.getValue().equals(REVIEWED_PERMISSIONS.get(entry.getKey())));
        if (!allowed) {
            throw new GitHubAppException(403, "GITHUB_PERMISSION_NOT_ALLOWED",
                    "requested GitHub permission is outside the reviewed manifest");
        }
        return Map.copyOf(result);
    }

    private record CacheKey(long installationId, long repositoryId,
                            Map<String, String> permissions) {
        private CacheKey {
            permissions = Map.copyOf(permissions);
        }
    }
}
