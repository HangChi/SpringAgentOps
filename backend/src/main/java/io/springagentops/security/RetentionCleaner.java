package io.springagentops.security;

import java.time.Instant;

public interface RetentionCleaner {

    RetentionResource resource();

    RetentionCleanupResult clean(String projectId, Instant cutoff, int batchSize);
}
