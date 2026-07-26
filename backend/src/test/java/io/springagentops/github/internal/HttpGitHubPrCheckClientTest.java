package io.springagentops.github.internal;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.springagentops.github.CheckRunClient;
import io.springagentops.github.GitHubInstallationTokenClient;
import io.springagentops.github.GitHubInstallationTokenProvider;
import io.springagentops.github.GitHubRepositoryManagement;
import io.springagentops.github.PullRequestClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.patch;
import static com.github.tomakehurst.wiremock.client.WireMock.patchRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

final class HttpGitHubPrCheckClientTest {
    private WireMockServer server;
    private HttpGitHubPrCheckClient client;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        client = new HttpGitHubPrCheckClient(
                URI.create(server.baseUrl()), tokens(), JsonMapper.builder().build(),
                Duration.ofSeconds(2));
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void readsPullRequestAndPaginatesChangedFilesWithVersionedHeaders() {
        server.stubFor(get(urlEqualTo("/repos/octo-org/repo/pulls/42"))
                .willReturn(json(200, """
                        {"number":42,"draft":false,"changed_files":2,
                         "head":{"sha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                                 "repo":{"fork":true}},
                         "base":{"ref":"main"}}
                        """)));
        server.stubFor(get(urlEqualTo("/repos/octo-org/repo/pulls/42/files?per_page=100&page=1"))
                .willReturn(json(200, "[{\"filename\":\"backend/A.java\"}]")
                        .withHeader("Link", "<" + server.baseUrl()
                                + "/repos/octo-org/repo/pulls/42/files?per_page=100&page=2>; rel=\"next\"")));
        server.stubFor(get(urlEqualTo("/repos/octo-org/repo/pulls/42/files?per_page=100&page=2"))
                .willReturn(json(200, "[{\"filename\":\"backend/B.java\"}]")));

        PullRequestClient.Snapshot snapshot =
                client.get("project-a", "R_repo", "octo-org/repo", 42);

        assertThat(snapshot.headSha())
                .isEqualTo("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
        assertThat(snapshot.baseBranch()).isEqualTo("main");
        assertThat(snapshot.fork()).isTrue();
        assertThat(snapshot.changedPaths()).containsExactly("backend/A.java", "backend/B.java");
        assertThat(snapshot.filesComplete()).isTrue();
        server.verify(getRequestedFor(urlEqualTo("/repos/octo-org/repo/pulls/42"))
                .withHeader("Authorization", equalTo("Bearer ghs_test_secret"))
                .withHeader("Accept", equalTo("application/vnd.github+json"))
                .withHeader("X-GitHub-Api-Version", equalTo("2026-03-10")));
    }

    @Test
    void createsIdempotentCheckAndUpdatesWithoutSendingSecretsInBody() {
        server.stubFor(get(urlEqualTo("/repos/octo-org/repo/commits/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/check-runs?check_name=SpringAgentOps%20%2F%20regression"))
                .willReturn(json(200, "{\"check_runs\":[]}")));
        server.stubFor(post(urlEqualTo("/repos/octo-org/repo/check-runs"))
                .willReturn(json(201, "{\"id\":501}")));
        server.stubFor(patch(urlEqualTo("/repos/octo-org/repo/check-runs/501"))
                .willReturn(json(200, "{\"id\":501}")));
        CheckRunClient.Output output =
                new CheckRunClient.Output("queued", "safe summary", "https://report");

        long id = client.create(new CheckRunClient.Create(
                "project-a", "R_repo", "octo-org/repo",
                "SpringAgentOps / regression",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", UUID.randomUUID().toString(),
                CheckRunClient.Status.QUEUED, output));
        client.update(new CheckRunClient.Update(
                "project-a", "R_repo", "octo-org/repo", id,
                CheckRunClient.Status.COMPLETED, CheckRunClient.Conclusion.SUCCESS, output));

        assertThat(id).isEqualTo(501);
        server.verify(postRequestedFor(urlEqualTo("/repos/octo-org/repo/check-runs"))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock
                        .matchingJsonPath("$.external_id")));
        server.verify(patchRequestedFor(urlEqualTo("/repos/octo-org/repo/check-runs/501"))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock
                        .equalToJson("""
                                {"status":"completed","conclusion":"success",
                                 "details_url":"https://report",
                                 "output":{"title":"queued","summary":"safe summary"}}
                                """, true, true)));
    }

    private static GitHubInstallationTokenProvider tokens() {
        GitHubRepositoryManagement repositories = new GitHubRepositoryManagement() {
            @Override public Binding bind(String projectId, String actorId,
                                          String repositoryNodeId, long installationId) {
                throw new UnsupportedOperationException();
            }
            @Override public Binding unbind(String projectId, String actorId,
                                            String repositoryNodeId, long expectedVersion) {
                throw new UnsupportedOperationException();
            }
            @Override public Optional<Binding> get(String projectId, String repositoryNodeId) {
                return Optional.empty();
            }
            @Override public TokenScope tokenScope(String projectId, String repositoryNodeId) {
                return new TokenScope("github.com", 991, "R_repo", 101, "project-a");
            }
        };
        GitHubInstallationTokenClient tokenClient = request ->
                new GitHubInstallationTokenClient.Response(
                        "ghs_test_secret", Instant.parse("2026-07-26T07:00:00Z"));
        return new GitHubInstallationTokenProvider(repositories, tokenClient,
                Clock.fixed(Instant.parse("2026-07-26T05:00:00Z"), ZoneOffset.UTC),
                Duration.ofMinutes(5));
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder json(
            int status, String body) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/json")
                .withBody(body);
    }
}
