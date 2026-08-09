package io.springagentops.security;

import java.security.Principal;
import java.util.Objects;
import java.util.UUID;

/** Shared non-enumerating decision service for every Project resource. */
public final class ProjectAccessDecisions {

    private final ProjectMembershipLookup memberships;
    private final ProjectAuthorizationPolicy policy;
    private final ProjectSlugDirectory slugs;

    public ProjectAccessDecisions(
            ProjectMembershipLookup memberships, ProjectAuthorizationPolicy policy) {
        this(memberships, policy, null);
    }

    public ProjectAccessDecisions(
            ProjectMembershipLookup memberships,
            ProjectAuthorizationPolicy policy,
            ProjectSlugDirectory slugs) {
        this.memberships = Objects.requireNonNull(memberships, "memberships");
        this.policy = Objects.requireNonNull(policy, "policy");
        this.slugs = slugs;
    }

    public boolean allowed(
            Principal principal, String projectId, ProjectPermission permission) {
        if (principal == null || projectId == null || permission == null) {
            return false;
        }
        UUID scope = scope(projectId);
        if (scope == null) {
            return false;
        }
        return memberships.role(scope, principal.getName())
                .filter(role -> policy.isAllowed(role, permission, memberships.isArchived(scope)))
                .isPresent();
    }

    private UUID scope(String projectId) {
        if (slugs != null) {
            return slugs.resolve(projectId).orElse(null);
        }
        try {
            return UUID.fromString(projectId);
        }
        catch (IllegalArgumentException invalidScope) {
            return null;
        }
    }
}
