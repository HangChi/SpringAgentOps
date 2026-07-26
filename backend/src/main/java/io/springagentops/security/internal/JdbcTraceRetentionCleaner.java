package io.springagentops.security.internal;

import java.time.Instant;
import java.util.Objects;

import io.springagentops.security.RetentionCleaner;
import io.springagentops.security.RetentionCleanupResult;
import io.springagentops.security.RetentionResource;
import io.springagentops.trace.TraceRetention;

/** Bridges the existing bounded trace/content retention implementation. */
public final class JdbcTraceRetentionCleaner implements RetentionCleaner {

    private final TraceRetention retention;
    private final RetentionResource resource;

    public JdbcTraceRetentionCleaner(
            TraceRetention retention, RetentionResource resource) {
        this.retention = Objects.requireNonNull(retention, "retention");
        if (resource != RetentionResource.TRACE && resource != RetentionResource.CONTENT) {
            throw new IllegalArgumentException("resource must be TRACE or CONTENT");
        }
        this.resource = resource;
    }

    @Override
    public RetentionResource resource() {
        return resource;
    }

    @Override
    public RetentionCleanupResult clean(String projectId, Instant cutoff, int batchSize) {
        TraceRetention.Result result =
                resource == RetentionResource.TRACE
                        ? retention.deleteExpiredTraces(projectId, cutoff, batchSize)
                        : retention.deleteExpiredContent(projectId, cutoff, batchSize);
        return new RetentionCleanupResult(
                result.selected(), result.deleted(), result.retryScheduled());
    }
}
