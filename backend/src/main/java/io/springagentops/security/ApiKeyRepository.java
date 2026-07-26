package io.springagentops.security;

import java.util.Optional;
import java.util.UUID;

public interface ApiKeyRepository {
    void insert(StoredApiKey key);
    Optional<StoredApiKey> find(UUID id);
    Optional<StoredApiKey> findByPrefix(String prefix);
    void replace(StoredApiKey key, long expectedVersion);
}
