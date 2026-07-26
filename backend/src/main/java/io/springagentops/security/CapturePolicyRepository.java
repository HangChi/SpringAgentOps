package io.springagentops.security;

import java.util.Optional;
import java.util.UUID;

public interface CapturePolicyRepository {
    long nextVersion(UUID projectId);
    void insert(CapturePolicyVersion policy);
    Optional<CapturePolicyVersion> current(UUID projectId);
}
