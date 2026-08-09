package io.springagentops.security;

import java.util.Optional;
import java.util.UUID;

/** Maps stable public Project slugs to security-control-plane identifiers. */
public interface ProjectSlugDirectory {
    Optional<UUID> resolve(String slug);
    Optional<String> slug(UUID projectId);
    void link(String slug, UUID projectId);
}
