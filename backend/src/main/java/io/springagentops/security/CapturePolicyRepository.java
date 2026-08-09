package io.springagentops.security;

import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface CapturePolicyRepository {
    long nextVersion(UUID projectId);
    void insert(CapturePolicyVersion policy);
    Optional<CapturePolicyVersion> current(UUID projectId);
    default List<CapturePolicyVersion> list(UUID projectId, int limit) { return List.of(); }
}
