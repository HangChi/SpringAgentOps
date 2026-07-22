package io.springagentops.trace.query;

import java.security.Principal;

/** Authorization boundary supplied by the future Identity/Project module. */
@FunctionalInterface
public interface ProjectAccessAuthorizer {

    boolean canRead(Principal principal, String projectId);
}
