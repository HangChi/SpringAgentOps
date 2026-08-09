package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;

/** Resolves an authenticated user and public Project slug to a control-plane principal. */
public final class ProjectPrincipalResolver {

    private final ProjectSlugDirectory slugs;
    private final ProjectMembershipLookup memberships;

    public ProjectPrincipalResolver(
            ProjectSlugDirectory slugs, ProjectMembershipLookup memberships) {
        this.slugs = Objects.requireNonNull(slugs, "slugs");
        this.memberships = Objects.requireNonNull(memberships, "memberships");
    }

    public ProjectPrincipal resolve(Principal principal, String projectSlug) {
        if (principal == null || projectSlug == null) {
            throw new ProjectAccessDeniedException();
        }
        var projectId = slugs.resolve(projectSlug)
                .orElseThrow(ProjectAccessDeniedException::new);
        var role = memberships.role(projectId, principal.getName())
                .orElseThrow(ProjectAccessDeniedException::new);
        return new ProjectPrincipal(principal.getName(), projectId, role);
    }
}
