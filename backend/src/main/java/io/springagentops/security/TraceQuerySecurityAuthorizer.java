package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;

import io.springagentops.trace.query.ProjectAccessAuthorizer;

public final class TraceQuerySecurityAuthorizer implements ProjectAccessAuthorizer {

    private final ProjectAccessDecisions decisions;

    public TraceQuerySecurityAuthorizer(ProjectAccessDecisions decisions) {
        this.decisions = Objects.requireNonNull(decisions, "decisions");
    }

    @Override
    public boolean canRead(Principal principal, String projectId) {
        return decisions.allowed(principal, projectId, ProjectPermission.DATA_READ);
    }
}
