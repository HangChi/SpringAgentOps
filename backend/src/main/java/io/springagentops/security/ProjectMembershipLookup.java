package io.springagentops.security;

import java.util.Optional;
import java.util.UUID;

/** Project-scoped membership and state lookup used by all resource adapters. */
public interface ProjectMembershipLookup {
    Optional<ProjectRole> role(UUID projectId, String userId);
    boolean isArchived(UUID projectId);
}
