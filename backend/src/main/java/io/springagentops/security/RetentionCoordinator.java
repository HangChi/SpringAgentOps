package io.springagentops.security;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Executes one bounded, project-scoped pass over every retention resource. */
public final class RetentionCoordinator {

    private static final int MAX_BATCH = 1_000;

    private final Map<RetentionResource, RetentionCleaner> cleaners;
    private final AuditPort audit;
    private final Clock clock;

    public RetentionCoordinator(List<RetentionCleaner> cleaners, AuditPort audit, Clock clock) {
        Objects.requireNonNull(cleaners, "cleaners");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        EnumMap<RetentionResource, RetentionCleaner> indexed =
                new EnumMap<>(RetentionResource.class);
        for (RetentionCleaner cleaner : cleaners) {
            Objects.requireNonNull(cleaner, "cleaner");
            if (indexed.put(cleaner.resource(), cleaner) != null) {
                throw new IllegalArgumentException(
                        "duplicate retention cleaner for " + cleaner.resource());
            }
        }
        if (indexed.size() != RetentionResource.values().length) {
            throw new IllegalArgumentException("a cleaner is required for every retention resource");
        }
        this.cleaners = Map.copyOf(indexed);
    }

    public RetentionRunResult execute(
            ProjectPrincipal actor, Instant cutoff, int batchSize) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(cutoff, "cutoff");
        if (actor.role() != ProjectRole.OWNER) {
            throw new ProjectAccessDeniedException();
        }
        if (batchSize < 1 || batchSize > MAX_BATCH) {
            throw new IllegalArgumentException("batchSize must be between 1 and 1000");
        }

        UUID runId = UUID.randomUUID();
        Instant startedAt = clock.instant();
        int selected = 0;
        int deleted = 0;
        int retries = 0;
        for (RetentionResource resource : RetentionResource.values()) {
            RetentionCleanupResult result = cleaners.get(resource).clean(
                    actor.projectId().toString(), cutoff, batchSize);
            selected += result.selected();
            deleted += result.deleted();
            retries += result.retryScheduled();
        }
        Instant completedAt = clock.instant();
        audit.append(new AuditEvent(
                UUID.randomUUID(),
                actor.userId(),
                completedAt,
                actor.projectId(),
                "RETENTION_COMPLETED",
                "retention-run:" + runId,
                AuditSummary.digest(Map.of(
                        "selected", selected,
                        "deleted", deleted,
                        "retryScheduled", retries))));
        return new RetentionRunResult(
                runId,
                actor.projectId(),
                startedAt,
                completedAt,
                RetentionRunResult.Status.COMPLETED,
                selected,
                deleted,
                retries);
    }
}
