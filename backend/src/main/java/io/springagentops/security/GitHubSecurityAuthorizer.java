package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;

import io.springagentops.github.GitHubProjectAuthorizer;

public final class GitHubSecurityAuthorizer implements GitHubProjectAuthorizer {

    private final ProjectAccessDecisions decisions;

    public GitHubSecurityAuthorizer(ProjectAccessDecisions decisions) {
        this.decisions = Objects.requireNonNull(decisions, "decisions");
    }

    @Override
    public boolean canRead(Principal principal, String projectId) {
        return decisions.allowed(principal, projectId, ProjectPermission.PROJECT_READ);
    }

    @Override
    public boolean canWrite(Principal principal, String projectId) {
        return decisions.allowed(principal, projectId, ProjectPermission.INTEGRATION_MANAGE);
    }
}
