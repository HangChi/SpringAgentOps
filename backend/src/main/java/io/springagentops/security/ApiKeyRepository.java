package io.springagentops.security;

import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface ApiKeyRepository {
    void insert(StoredApiKey key);
    Optional<StoredApiKey> find(UUID id);
    Optional<StoredApiKey> findByPrefix(String prefix);
    void replace(StoredApiKey key, long expectedVersion);
    default List<StoredApiKey> list(UUID projectId, int limit) { return List.of(); }
}
