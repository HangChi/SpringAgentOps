package io.springagentops.security;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class RetentionCoordinatorTest {

    @Test
    void traceContentAndGitHubCleanupProduceOneSafeAuditableResult() {
        UUID projectId = UUID.randomUUID();
        List<String> scopes = new ArrayList<>();
        List<AuditEvent> audit = new ArrayList<>();
        RetentionCoordinator coordinator = new RetentionCoordinator(
                List.of(
                        cleaner(RetentionResource.TRACE, 4, scopes),
                        cleaner(RetentionResource.CONTENT, 3, scopes),
                        cleaner(RetentionResource.GITHUB_DELIVERY, 2, scopes)),
                audit::add,
                Clock.fixed(Instant.parse("2026-07-26T00:00:00Z"), ZoneOffset.UTC));
        ProjectPrincipal owner =
                new ProjectPrincipal("alice", projectId, ProjectRole.OWNER);

        RetentionRunResult result = coordinator.execute(
                owner, Instant.parse("2026-06-26T00:00:00Z"), 100);

        assertThat(result.status()).isEqualTo(RetentionRunResult.Status.COMPLETED);
        assertThat(result.deleted()).isEqualTo(9);
        assertThat(scopes).containsOnly(projectId.toString());
        assertThat(audit).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("RETENTION_COMPLETED");
            assertThat(event.summary()).matches("sha256:[0-9a-f]{64}");
        });
    }

    @Test
    void missingCleanerOrNonOwnerFailsClosedBeforeDeletingAnything() {
        List<String> scopes = new ArrayList<>();
        RetentionCoordinator complete = new RetentionCoordinator(
                List.of(
                        cleaner(RetentionResource.TRACE, 1, scopes),
                        cleaner(RetentionResource.CONTENT, 1, scopes),
                        cleaner(RetentionResource.GITHUB_DELIVERY, 1, scopes)),
                ignored -> {
                },
                Clock.systemUTC());
        ProjectPrincipal viewer =
                new ProjectPrincipal("viewer", UUID.randomUUID(), ProjectRole.VIEWER);

        assertThatThrownBy(() -> complete.execute(viewer, Instant.now(), 100))
                .isInstanceOf(ProjectAccessDeniedException.class);
        assertThat(scopes).isEmpty();
        assertThatThrownBy(() -> new RetentionCoordinator(
                List.of(
                        cleaner(RetentionResource.TRACE, 1, scopes),
                        cleaner(RetentionResource.CONTENT, 1, scopes)),
                ignored -> {
                },
                Clock.systemUTC()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static RetentionCleaner cleaner(
            RetentionResource resource, int deleted, List<String> scopes) {
        return new RetentionCleaner() {
            @Override
            public RetentionResource resource() {
                return resource;
            }

            @Override
            public RetentionCleanupResult clean(
                    String projectId, Instant cutoff, int batchSize) {
                scopes.add(projectId);
                return new RetentionCleanupResult(deleted, deleted, 0);
            }
        };
    }
}
