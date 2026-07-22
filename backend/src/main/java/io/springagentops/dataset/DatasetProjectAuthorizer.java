package io.springagentops.dataset;

import java.security.Principal;

/** Authorization boundary supplied by the Identity/Project module. */
public interface DatasetProjectAuthorizer {
    boolean canRead(Principal principal, String projectId);
    boolean canWrite(Principal principal, String projectId);
}
