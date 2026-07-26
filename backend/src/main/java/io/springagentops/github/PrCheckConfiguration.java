package io.springagentops.github;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record PrCheckConfiguration(
        UUID id, String projectId, String repositoryNodeId, UUID suiteId, String suiteName,
        String baseBranch, List<String> includePaths, List<String> excludePaths,
        String baselineChannel, UUID gateId, long gateVersion, boolean enabled, long version) {

    public PrCheckConfiguration {
        Objects.requireNonNull(id, "id is required");
        projectId = required(projectId, "projectId");
        repositoryNodeId = required(repositoryNodeId, "repositoryNodeId");
        Objects.requireNonNull(suiteId, "suiteId is required");
        suiteName = required(suiteName, "suiteName");
        baseBranch = required(baseBranch, "baseBranch");
        includePaths = includePaths == null ? List.of() : List.copyOf(includePaths);
        excludePaths = excludePaths == null ? List.of() : List.copyOf(excludePaths);
        baselineChannel = required(baselineChannel, "baselineChannel");
        Objects.requireNonNull(gateId, "gateId is required");
        if (gateVersion < 1) throw new IllegalArgumentException("gateVersion must be positive");
        if (version < 1) throw new IllegalArgumentException("version must be positive");
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }
}
