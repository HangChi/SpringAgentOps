package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;

import io.springagentops.dataset.DatasetProjectAuthorizer;

public final class DatasetSecurityAuthorizer implements DatasetProjectAuthorizer {

    private final ProjectAccessDecisions decisions;

    public DatasetSecurityAuthorizer(ProjectAccessDecisions decisions) {
        this.decisions = Objects.requireNonNull(decisions, "decisions");
    }

    @Override
    public boolean canRead(Principal principal, String projectId) {
        return decisions.allowed(principal, projectId, ProjectPermission.DATA_READ);
    }

    @Override
    public boolean canWrite(Principal principal, String projectId) {
        return decisions.allowed(principal, projectId, ProjectPermission.DATA_MANAGE);
    }
}
