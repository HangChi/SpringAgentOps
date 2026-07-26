package io.springagentops.github.internal;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.github.GitHubAppException;
import io.springagentops.github.GitHubAppJwtProvider;
import io.springagentops.github.GitHubInstallationTokenClient;

public final class HttpGitHubInstallationTokenClient implements GitHubInstallationTokenClient {
    private static final int MAX_RESPONSE_BYTES = 64 * 1024;
    private static final String API_VERSION = "2026-03-10";

    private final URI api;
    private final GitHubAppJwtProvider jwt;
    private final ObjectMapper json;
    private final Duration timeout;
    private final HttpClient http;

    public HttpGitHubInstallationTokenClient(
            URI api, GitHubAppJwtProvider jwt, ObjectMapper json, Duration timeout) {
        this(api, jwt, json, timeout,
                HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build());
    }

    HttpGitHubInstallationTokenClient(
            URI api, GitHubAppJwtProvider jwt, ObjectMapper json,
            Duration timeout, HttpClient http) {
        this.api = api;
        this.jwt = jwt;
        this.json = json;
        this.timeout = timeout;
        this.http = http;
    }

    @Override
    public Response create(Request request) {
        try {
            byte[] body = json.writeValueAsBytes(Map.of(
                    "repository_ids", new long[]{request.repositoryId()},
                    "permissions", request.permissions()));
            URI uri = URI.create(api.toString().replaceAll("/+$", "")
                    + "/app/installations/" + request.installationId() + "/access_tokens");
            HttpRequest httpRequest = HttpRequest.newBuilder(uri).timeout(timeout)
                    .header("Authorization", "Bearer " + jwt.createJwt())
                    .header("Accept", "application/vnd.github+json")
                    .header("Content-Type", "application/json")
                    .header("X-GitHub-Api-Version", API_VERSION)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
            HttpResponse<InputStream> response =
                    http.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 201) {
                response.body().close();
                throw new GitHubAppException(502, "GITHUB_TOKEN_REQUEST_REJECTED",
                        "GitHub rejected installation token request with HTTP "
                                + response.statusCode());
            }
            byte[] payload;
            try (InputStream stream = response.body()) {
                payload = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
            }
            if (payload.length > MAX_RESPONSE_BYTES) {
                throw new GitHubAppException(502, "GITHUB_TOKEN_RESPONSE_INVALID",
                        "GitHub installation token response is too large");
            }
            JsonNode root = json.readTree(payload);
            String token = root.path("token").asText(null);
            String expiry = root.path("expires_at").asText(null);
            if (token == null || token.isBlank() || expiry == null) {
                throw new GitHubAppException(502, "GITHUB_TOKEN_RESPONSE_INVALID",
                        "GitHub installation token response is invalid");
            }
            return new Response(token, Instant.parse(expiry));
        } catch (GitHubAppException exception) {
            throw exception;
        } catch (java.net.http.HttpTimeoutException exception) {
            throw new GitHubAppException(504, "GITHUB_TOKEN_TIMEOUT",
                    "GitHub installation token request timed out");
        } catch (Exception exception) {
            throw new GitHubAppException(502, "GITHUB_TOKEN_UNAVAILABLE",
                    "GitHub installation token request failed");
        }
    }
}
