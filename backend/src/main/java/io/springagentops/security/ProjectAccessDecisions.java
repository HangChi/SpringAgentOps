package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;
import java.util.UUID;

/** Shared non-enumerating decision service for every Project resource. */
public final class ProjectAccessDecisions {

    private final ProjectMembershipLookup memberships;
    private final ProjectAuthorizationPolicy policy;

    public ProjectAccessDecisions(
            ProjectMembershipLookup memberships, ProjectAuthorizationPolicy policy) {
        this.memberships = Objects.requireNonNull(memberships, "memberships");
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    public boolean allowed(
            Principal principal, String projectId, ProjectPermission permission) {
        if (principal == null || projectId == null || permission == null) {
            return false;
        }
        UUID scope;
        try {
            scope = UUID.fromString(projectId);
        }
        catch (IllegalArgumentException invalidScope) {
            return false;
        }
        return memberships.role(scope, principal.getName())
                .filter(role -> policy.isAllowed(role, permission, memberships.isArchived(scope)))
                .isPresent();
    }
}
