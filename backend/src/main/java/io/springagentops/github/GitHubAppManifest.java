package io.springagentops.github;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public record GitHubAppManifest(Map<String, String> repositoryPermissions,
                                Map<String, Set<String>> eventActions,
                                String apiVersion) {
    public GitHubAppManifest {
        repositoryPermissions = Map.copyOf(repositoryPermissions);
        Map<String, Set<String>> actions = new LinkedHashMap<>();
        eventActions.forEach((event, allowed) -> actions.put(event, Set.copyOf(allowed)));
        eventActions = Map.copyOf(actions);
        if (apiVersion == null || !apiVersion.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new IllegalArgumentException("GitHub API version is required");
        }
    }

    public boolean allows(String event, String action) {
        return eventActions.getOrDefault(event, Set.of()).contains(action);
    }

    public boolean knowsEvent(String event) {
        return eventActions.containsKey(event);
    }

    public static GitHubAppManifest defaults() {
        return new GitHubAppManifest(
                Map.of("metadata", "read", "pull_requests", "read", "checks", "write"),
                Map.of(
                        "installation", Set.of("created", "new_permissions_accepted",
                                "suspend", "unsuspend", "deleted"),
                        "installation_repositories", Set.of("added", "removed"),
                        "pull_request", Set.of("opened", "reopened", "synchronize",
                                "ready_for_review", "closed"),
                        "check_run", Set.of("rerequested", "requested_action")),
                "2026-03-10");
    }
}
