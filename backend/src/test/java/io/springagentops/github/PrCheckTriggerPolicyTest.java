package io.springagentops.github;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class PrCheckTriggerPolicyTest {
    private final PrCheckTriggerPolicy policy = new PrCheckTriggerPolicy();
    private final PrCheckConfiguration configuration = new PrCheckConfiguration(
            UUID.fromString("00000000-0000-0000-0000-000000000013"),
            "project-a", "R_repo",
            UUID.fromString("00000000-0000-0000-0000-000000000008"),
            "regression", "main", List.of("backend/**"), List.of("backend/generated/**"),
            "stable", UUID.fromString("00000000-0000-0000-0000-000000000011"),
            4L, true, 7L);

    @Test
    void triggersAllowedReadyPullRequestWhenIncludedPathMatches() {
        var request = request("synchronize", false, "main",
                List.of("docs/readme.md", "backend/src/App.java"), true);

        assertThat(policy.evaluate(configuration, request))
                .isEqualTo(new PrCheckTriggerPolicy.Decision(
                        PrCheckTriggerPolicy.Outcome.TRIGGER, "MATCHED"));
    }

    @Test
    void skipsDraftDisallowedBranchAndExcludedOrUnmatchedPaths() {
        assertThat(policy.evaluate(configuration, request("opened", true, "main",
                List.of("backend/src/App.java"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.SKIP);
        assertThat(policy.evaluate(configuration, request("closed", false, "main",
                List.of("backend/src/App.java"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.SKIP);
        assertThat(policy.evaluate(configuration, request("opened", false, "release",
                List.of("backend/src/App.java"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.SKIP);
        assertThat(policy.evaluate(configuration, request("opened", false, "main",
                List.of("backend/generated/Client.java"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.SKIP);
        assertThat(policy.evaluate(configuration, request("opened", false, "main",
                List.of("docs/readme.md"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.SKIP);
    }

    @Test
    void incompleteChangedFilesAreNeutralInsteadOfGuessed() {
        assertThat(policy.evaluate(configuration, request("synchronize", false, "main",
                List.of("backend/src/App.java"), false)))
                .isEqualTo(new PrCheckTriggerPolicy.Decision(
                        PrCheckTriggerPolicy.Outcome.NOT_EVALUATED,
                        "TRIGGER_NOT_EVALUATED"));
    }

    @Test
    void supportsGitignoreStyleBasenameRootedAndDirectoryRules() {
        assertThat(policy.evaluate(withPaths(List.of("*.md"), List.of()),
                request("opened", false, "main", List.of("docs/readme.md"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.TRIGGER);
        assertThat(policy.evaluate(withPaths(List.of("/backend/**"), List.of()),
                request("opened", false, "main", List.of("backend/App.java"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.TRIGGER);
        assertThat(policy.evaluate(withPaths(List.of(), List.of("generated/")),
                request("opened", false, "main",
                        List.of("generated/client/App.java"), true)).outcome())
                .isEqualTo(PrCheckTriggerPolicy.Outcome.SKIP);
    }

    private PrCheckConfiguration withPaths(List<String> includes, List<String> excludes) {
        return new PrCheckConfiguration(
                configuration.id(), configuration.projectId(), configuration.repositoryNodeId(),
                configuration.suiteId(), configuration.suiteName(), configuration.baseBranch(),
                includes, excludes, configuration.baselineChannel(), configuration.gateId(),
                configuration.gateVersion(), configuration.enabled(), configuration.version());
    }

    private static PrCheckTriggerPolicy.Request request(
            String action, boolean draft, String baseBranch, List<String> paths,
            boolean filesComplete) {
        return new PrCheckTriggerPolicy.Request(
                action, draft, baseBranch, paths, filesComplete, false,
                Set.of("pull_requests:read", "checks:write"));
    }
}
