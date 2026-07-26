package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;

import io.springagentops.evaluation.EvaluationProjectAuthorizer;

public final class EvaluationSecurityAuthorizer implements EvaluationProjectAuthorizer {

    private final ProjectAccessDecisions decisions;

    public EvaluationSecurityAuthorizer(ProjectAccessDecisions decisions) {
        this.decisions = Objects.requireNonNull(decisions, "decisions");
    }

    @Override
    public boolean canRead(Principal principal, String projectId) {
        return decisions.allowed(principal, projectId, ProjectPermission.RUN_READ);
    }

    @Override
    public boolean canWrite(Principal principal, String projectId) {
        return decisions.allowed(principal, projectId, ProjectPermission.RUN_EXECUTE);
    }
}
