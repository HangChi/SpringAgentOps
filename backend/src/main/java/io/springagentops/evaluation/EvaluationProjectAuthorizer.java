package io.springagentops.evaluation;

import java.security.Principal;

public interface EvaluationProjectAuthorizer {
    boolean canRead(Principal principal, String projectId);
    boolean canWrite(Principal principal, String projectId);
}
