package io.springagentops.github.internal;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.springagentops.github.GitHubAppException;
import io.springagentops.github.GitHubInstallationTokenClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class HttpGitHubInstallationTokenClientTest {
    private WireMockServer server;
    private HttpGitHubInstallationTokenClient client;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        client = new HttpGitHubInstallationTokenClient(
                URI.create("http://localhost:" + server.port()),
                () -> "app-jwt", JsonMapper.builder().build(), Duration.ofSeconds(2));
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void requestsARepositoryScopedTokenWithReviewedPermissionsAndApiVersion() {
        server.stubFor(post("/app/installations/991/access_tokens")
                .willReturn(aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"token":"ghs_canary_secret",
                                 "expires_at":"2026-07-26T04:00:00Z"}
                                """)));

        GitHubInstallationTokenClient.Response response = client.create(
                new GitHubInstallationTokenClient.Request(
                        991, 101, Map.of("checks", "write", "pull_requests", "read")));

        assertThat(response.token()).isEqualTo("ghs_canary_secret");
        assertThat(response.expiresAt()).isEqualTo(Instant.parse("2026-07-26T04:00:00Z"));
        assertThat(response.toString()).doesNotContain("ghs_canary_secret");
        server.verify(postRequestedFor(urlEqualTo("/app/installations/991/access_tokens"))
                .withHeader("Authorization", equalTo("Bearer app-jwt"))
                .withHeader("Accept", equalTo("application/vnd.github+json"))
                .withHeader("X-GitHub-Api-Version", equalTo("2026-03-10"))
                .withRequestBody(equalToJson("""
                        {"repository_ids":[101],
                         "permissions":{"checks":"write","pull_requests":"read"}}
                        """)));
    }

    @Test
    void neverFollowsRedirectsOrReturnsResponseBodiesInErrors() {
        server.stubFor(post("/app/installations/991/access_tokens")
                .willReturn(aResponse().withStatus(302).withHeader("Location", "/leak")
                        .withBody("ghs_canary_secret")));
        server.stubFor(post("/leak").willReturn(aResponse().withStatus(200)));

        assertThatThrownBy(() -> client.create(new GitHubInstallationTokenClient.Request(
                991, 101, Map.of("pull_requests", "read"))))
                .isInstanceOf(GitHubAppException.class)
                .hasMessageNotContaining("ghs_canary_secret");
        server.verify(0, postRequestedFor(urlEqualTo("/leak")));
    }
}
