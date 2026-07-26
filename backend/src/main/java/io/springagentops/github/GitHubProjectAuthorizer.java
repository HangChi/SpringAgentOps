package io.springagentops.github;

import java.security.Principal;

public interface GitHubProjectAuthorizer {
    boolean canRead(Principal principal, String projectId);
    boolean canWrite(Principal principal, String projectId);
}
