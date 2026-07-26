package io.springagentops.github;

import java.util.List;

public interface PullRequestClient {
    Snapshot get(String projectId, String repositoryNodeId,
                 String repositoryFullName, long pullRequestNumber);

    record Snapshot(long number, String headSha, String baseBranch, boolean draft, boolean fork,
                    List<String> changedPaths, boolean filesComplete) {
        public Snapshot {
            changedPaths = changedPaths == null ? List.of() : List.copyOf(changedPaths);
        }
    }
}
