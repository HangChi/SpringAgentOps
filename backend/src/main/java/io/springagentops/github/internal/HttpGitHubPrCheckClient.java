package io.springagentops.github.internal;

import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpHeaders;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.github.CheckRunClient;
import io.springagentops.github.GitHubApiException;
import io.springagentops.github.GitHubInstallationTokenProvider;
import io.springagentops.github.PullRequestClient;

public final class HttpGitHubPrCheckClient implements PullRequestClient, CheckRunClient {
    private static final String API_VERSION = "2026-03-10";
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    private static final Map<String, String> READ_PERMISSIONS =
            Map.of("pull_requests", "read", "metadata", "read");
    private static final Map<String, String> CHECK_PERMISSIONS =
            Map.of("checks", "write", "metadata", "read");

    private final URI api;
    private final GitHubInstallationTokenProvider tokens;
    private final ObjectMapper json;
    private final Duration timeout;
    private final HttpClient http;

    public HttpGitHubPrCheckClient(
            URI api, GitHubInstallationTokenProvider tokens,
            ObjectMapper json, Duration timeout) {
        this(api, tokens, json, timeout,
                HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build());
    }

    HttpGitHubPrCheckClient(
            URI api, GitHubInstallationTokenProvider tokens, ObjectMapper json,
            Duration timeout, HttpClient http) {
        this.api = URI.create(api.toString().replaceAll("/+$", ""));
        this.tokens = tokens;
        this.json = json;
        this.timeout = timeout;
        this.http = http;
    }

    @Override
    public Snapshot get(
            String projectId, String repositoryNodeId,
            String repositoryFullName, long pullRequestNumber) {
        requireRepository(repositoryFullName);
        String token = tokens.tokenFor(
                projectId, repositoryNodeId, READ_PERMISSIONS).authorizationValue();
        String root = "/repos/" + repositoryFullName + "/pulls/" + pullRequestNumber;
        JsonNode pullRequest = send("GET", root, token, null, 200);
        String headSha = requiredText(pullRequest.path("head"), "sha");
        String baseBranch = requiredText(pullRequest.path("base"), "ref");
        int expectedFiles = pullRequest.path("changed_files").asInt(-1);
        if (expectedFiles < 0) {
            return new Snapshot(pullRequestNumber, headSha, baseBranch,
                    pullRequest.path("draft").asBoolean(false), fork(pullRequest),
                    List.of(), false);
        }
        List<String> files = new ArrayList<>();
        boolean complete = true;
        int page = 1;
        while (files.size() < expectedFiles && page <= 30) {
            ApiResponse pageResponse = sendResponse("GET",
                    root + "/files?per_page=100&page=" + page,
                    token, null, 200);
            JsonNode response = pageResponse.payload();
            if (!response.isArray()) {
                complete = false;
                break;
            }
            int before = files.size();
            response.forEach(item -> {
                String filename = item.path("filename").asText(null);
                if (filename != null && !filename.isBlank()) files.add(filename);
            });
            boolean hasNext = pageResponse.headers().firstValue("Link")
                    .filter(value -> value.contains("rel=\"next\"")).isPresent();
            if (files.size() == before || !hasNext) break;
            page++;
        }
        complete = complete && files.size() == expectedFiles;
        return new Snapshot(pullRequestNumber, headSha, baseBranch,
                pullRequest.path("draft").asBoolean(false), fork(pullRequest),
                files, complete);
    }

    @Override
    public long create(Create command) {
        requireRepository(command.repositoryFullName());
        String token = tokens.tokenFor(command.projectId(), command.repositoryNodeId(),
                CHECK_PERMISSIONS).authorizationValue();
        String encodedName = URLEncoder.encode(command.name(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        JsonNode existing = send("GET", "/repos/" + command.repositoryFullName()
                        + "/commits/" + command.headSha() + "/check-runs?check_name=" + encodedName,
                token, null, 200);
        if (existing.path("check_runs").isArray()) {
            for (JsonNode item : existing.path("check_runs")) {
                if (command.externalId().equals(item.path("external_id").asText(null))
                        && item.path("id").canConvertToLong()) {
                    return item.path("id").longValue();
                }
            }
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", command.name());
        payload.put("head_sha", command.headSha());
        payload.put("external_id", command.externalId());
        payload.put("status", status(command.status()));
        addOutput(payload, command.output());
        JsonNode response = send("POST", "/repos/" + command.repositoryFullName()
                + "/check-runs", token, write(payload), 201);
        if (!response.path("id").canConvertToLong()) throw invalidResponse();
        return response.path("id").longValue();
    }

    @Override
    public void update(Update command) {
        requireRepository(command.repositoryFullName());
        String token = tokens.tokenFor(command.projectId(), command.repositoryNodeId(),
                CHECK_PERMISSIONS).authorizationValue();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", status(command.status()));
        if (command.conclusion() != null) {
            payload.put("conclusion", command.conclusion().name().toLowerCase());
        }
        addOutput(payload, command.output());
        send("PATCH", "/repos/" + command.repositoryFullName() + "/check-runs/"
                + command.checkRunId(), token, write(payload), 200);
    }

    private JsonNode send(
            String method, String path, String token, byte[] body, int expectedStatus) {
        return sendResponse(method, path, token, body, expectedStatus).payload();
    }

    private ApiResponse sendResponse(
            String method, String path, String token, byte[] body, int expectedStatus) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(api.resolve(path))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", API_VERSION);
            if (body == null) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofByteArray(body));
            }
            HttpResponse<InputStream> response =
                    http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != expectedStatus) {
                response.body().close();
                boolean limited = response.statusCode() == 429
                        || response.statusCode() >= 500
                        || (response.statusCode() == 403
                        && (response.headers().firstValue("Retry-After").isPresent()
                        || response.headers().firstValue("X-RateLimit-Remaining")
                        .filter("0"::equals).isPresent()));
                throw new GitHubApiException(response.statusCode(),
                        "GitHub API request failed with HTTP " + response.statusCode(), limited);
            }
            byte[] payload;
            try (InputStream stream = response.body()) {
                payload = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
            }
            if (payload.length > MAX_RESPONSE_BYTES) throw invalidResponse();
            JsonNode result = json.readTree(payload);
            if (result == null) throw invalidResponse();
            return new ApiResponse(result, response.headers());
        } catch (GitHubApiException exception) {
            throw exception;
        } catch (java.net.http.HttpTimeoutException exception) {
            throw GitHubApiException.retryable(504, "GitHub API request timed out");
        } catch (Exception exception) {
            throw GitHubApiException.retryable(502, "GitHub API request failed");
        }
    }

    private byte[] write(Map<String, Object> payload) {
        try {
            return json.writeValueAsBytes(payload);
        } catch (Exception exception) {
            throw new IllegalArgumentException("GitHub Check Run payload is invalid", exception);
        }
    }

    private static void addOutput(Map<String, Object> payload, Output output) {
        if (output == null) return;
        if (output.detailsUrl() != null) payload.put("details_url", output.detailsUrl());
        payload.put("output", Map.of("title", output.title(), "summary", output.summary()));
    }

    private static String status(Status value) {
        return value.name().toLowerCase();
    }

    private static boolean fork(JsonNode pullRequest) {
        return pullRequest.path("head").path("repo").path("fork").asBoolean(false);
    }

    private static String requiredText(JsonNode parent, String field) {
        String value = parent.path(field).asText(null);
        if (value == null || value.isBlank()) throw invalidResponse();
        return value;
    }

    private static void requireRepository(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
            throw new IllegalArgumentException("invalid GitHub repository full name");
        }
    }

    private static GitHubApiException invalidResponse() {
        return new GitHubApiException(502, "GitHub API response is invalid", false);
    }

    private record ApiResponse(JsonNode payload, HttpHeaders headers) { }
}
