package io.springagentops.github;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class GitHubInstallationTokenProviderTest {

    @Test
    void cachesOnlyTheExactRepositoryAndPermissionScopeAndRefreshesBeforeExpiry() {
        MutableClock clock = new MutableClock(Instant.parse("2026-07-26T03:00:00Z"));
        AtomicInteger calls = new AtomicInteger();
        GitHubInstallationTokenClient client = request -> new GitHubInstallationTokenClient.Response(
                "ghs_secret_" + calls.incrementAndGet(), clock.instant().plusSeconds(3600));
        GitHubInstallationTokenProvider provider = new GitHubInstallationTokenProvider(
                repositories(), client, clock, Duration.ofSeconds(30));

        GitHubInstallationToken first = provider.tokenFor(
                "project-alpha", "R_repo", Map.of("pull_requests", "read"));
        GitHubInstallationToken cached = provider.tokenFor(
                "project-alpha", "R_repo", Map.of("pull_requests", "read"));

        assertThat(first.authorizationValue()).isEqualTo("ghs_secret_1");
        assertThat(cached.authorizationValue()).isEqualTo("ghs_secret_1");
        assertThat(first.toString()).doesNotContain("ghs_secret");
        assertThat(calls).hasValue(1);

        clock.advance(Duration.ofMinutes(59).plusSeconds(31));
        assertThat(provider.tokenFor("project-alpha", "R_repo",
                Map.of("pull_requests", "read")).authorizationValue()).isEqualTo("ghs_secret_2");
        assertThat(calls).hasValue(2);
    }

    @Test
    void rejectsPermissionsOutsideTheReviewedManifestBeforeCallingGitHub() {
        AtomicInteger calls = new AtomicInteger();
        GitHubInstallationTokenProvider provider = new GitHubInstallationTokenProvider(
                repositories(), request -> {
                    calls.incrementAndGet();
                    return new GitHubInstallationTokenClient.Response(
                            "never", Instant.parse("2026-07-26T04:00:00Z"));
                }, Clock.fixed(Instant.parse("2026-07-26T03:00:00Z"), ZoneOffset.UTC),
                Duration.ofSeconds(30));

        assertThatThrownBy(() -> provider.tokenFor(
                "project-alpha", "R_repo", Map.of("contents", "read")))
                .isInstanceOf(GitHubAppException.class)
                .extracting(error -> ((GitHubAppException) error).code())
                .isEqualTo("GITHUB_PERMISSION_NOT_ALLOWED");
        assertThat(calls).hasValue(0);
    }

    private static GitHubRepositoryManagement repositories() {
        return new GitHubRepositoryManagement() {
            @Override
            public Binding bind(String projectId, String actorId, String repositoryNodeId,
                                long installationId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Binding unbind(String projectId, String actorId, String repositoryNodeId,
                                  long expectedVersion) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<Binding> get(String projectId, String repositoryNodeId) {
                return Optional.empty();
            }

            @Override
            public TokenScope tokenScope(String projectId, String repositoryNodeId) {
                if (!"project-alpha".equals(projectId) || !"R_repo".equals(repositoryNodeId)) {
                    throw new GitHubAppException(404, "RESOURCE_NOT_FOUND", "not found");
                }
                return new TokenScope("github.com", 991, "R_repo", 101, projectId);
            }
        };
    }

    private static final class MutableClock extends Clock {
        private Instant now;
        private MutableClock(Instant now) { this.now = now; }
        void advance(Duration duration) { now = now.plus(duration); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
