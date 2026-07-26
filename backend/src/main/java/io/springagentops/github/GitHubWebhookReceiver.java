package io.springagentops.github;

import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.http.MediaType;

public final class GitHubWebhookReceiver {
    private final ObjectMapper json;
    private final GitHubWebhookVerifier verifier;
    private final GitHubWebhookStore store;
    private final GitHubAppManifest manifest;
    private final GitHubAppProperties properties;
    private final GitHubWebhookRateLimiter rateLimiter;
    private final MeterRegistry meters;
    private final Clock clock;

    public GitHubWebhookReceiver(ObjectMapper json, GitHubWebhookVerifier verifier,
                                 GitHubWebhookStore store, GitHubAppManifest manifest,
                                 GitHubAppProperties properties,
                                 GitHubWebhookRateLimiter rateLimiter,
                                 MeterRegistry meters, Clock clock) {
        this.json = json;
        this.verifier = verifier;
        this.store = store;
        this.manifest = manifest;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.meters = meters;
        this.clock = clock;
    }

    public Receipt receive(Request request) {
        if (request == null || request.rawBody() == null) throw invalid("request is required");
        if (request.rawBody().length > properties.maxBodyBytes()) {
            throw problem(413, "WEBHOOK_BODY_TOO_LARGE", "webhook body exceeds the configured limit");
        }
        requireJson(request.contentType());
        requireHeader(request.deliveryId(), "X-GitHub-Delivery", "[A-Za-z0-9._:-]{1,128}");
        requireHeader(request.event(), "X-GitHub-Event", "[a-z_]{1,64}");
        Instant now = clock.instant();
        if (!rateLimiter.allow(request.clientKey(), now)) {
            meters.counter("springagentops.github.webhook", "result", "rate_limited").increment();
            throw problem(429, "WEBHOOK_RATE_LIMITED", "webhook rate limit exceeded");
        }
        String keyVersion = verifier.verify(request.rawBody(), request.signature(), now)
                .orElseThrow(() -> {
                    meters.counter("springagentops.github.webhook", "result", "invalid_signature")
                            .increment();
                    return problem(401, "INVALID_WEBHOOK_SIGNATURE",
                            "webhook signature verification failed");
                });
        JsonNode payload = parse(request.rawBody());
        String action = text(payload, "action", true);
        Optional<GitHubEventAccepted> summary = manifest.allows(request.event(), action)
                ? Optional.of(summary(request.deliveryId(), request.event(), action, payload, now))
                : Optional.empty();
        GitHubWebhookStore.Delivery delivery = new GitHubWebhookStore.Delivery(
                request.deliveryId(), new GitHubWebhookStore.Event(request.event(), action, summary),
                digest(request.rawBody()), keyVersion, now, now.plus(properties.deliveryRetention()));
        GitHubWebhookStore.SaveResult saved = store.save(delivery);
        if (saved == GitHubWebhookStore.SaveResult.DUPLICATE) {
            meters.counter("springagentops.github.webhook", "result", "duplicate").increment();
            return new Receipt(Status.DUPLICATE, request.deliveryId());
        }
        Status status = summary.isPresent() ? Status.ACCEPTED : Status.IGNORED;
        meters.counter("springagentops.github.webhook", "result", status.name().toLowerCase())
                .increment();
        return new Receipt(status, request.deliveryId());
    }

    private GitHubEventAccepted summary(String deliveryId, String event, String action,
                                        JsonNode payload, Instant now) {
        JsonNode installation = requiredObject(payload, "installation");
        long installationId = positiveLong(installation, "id");
        List<GitHubEventAccepted.Repository> repositories = switch (event) {
            case "installation_repositories" -> repositories(payload.path(
                    "added".equals(action) ? "repositories_added" : "repositories_removed"));
            case "installation" -> optionalRepositories(payload.path("repositories"));
            case "pull_request", "check_run" -> List.of(repository(requiredObject(payload, "repository")));
            default -> List.of();
        };
        JsonNode account = installation.path("account");
        Map<String, String> permissions = strings(installation.path("permissions"));
        Long pullRequest = event.equals("pull_request") ? Long.valueOf(positiveLong(payload, "number"))
                : checkRunPullRequest(payload);
        String headSha = event.equals("pull_request")
                ? text(requiredObject(requiredObject(payload, "pull_request"), "head"), "sha", true)
                : nullableText(payload.path("check_run"), "head_sha");
        String baseSha = event.equals("pull_request")
                ? text(requiredObject(requiredObject(payload, "pull_request"), "base"), "sha", true)
                : null;
        Long checkRunId = event.equals("check_run")
                ? nullablePositiveLong(payload.path("check_run"), "id") : null;
        Long senderId = payload.path("sender").isObject()
                ? nullablePositiveLong(payload.path("sender"), "id") : null;
        return new GitHubEventAccepted("github.event-accepted.v1", deliveryId, event, action,
                installationId, repositories, pullRequest, headSha, baseSha, checkRunId, senderId,
                nullableText(account, "node_id"), nullableText(account, "login"), permissions,
                nullableText(installation, "repository_selection"), now);
    }

    private JsonNode parse(byte[] body) {
        try {
            JsonNode value = json.readTree(body);
            if (value == null || !value.isObject()) throw invalid("webhook payload must be an object");
            return value;
        } catch (GitHubAppException exception) {
            throw exception;
        } catch (Exception exception) {
            throw problem(422, "INVALID_WEBHOOK_PAYLOAD", "webhook payload is not valid JSON");
        }
    }

    private static List<GitHubEventAccepted.Repository> repositories(JsonNode values) {
        if (!values.isArray()) throw invalid("repository change list is required");
        List<GitHubEventAccepted.Repository> result = new ArrayList<>();
        values.forEach(item -> result.add(repository(item)));
        if (result.isEmpty()) throw invalid("repository change list must not be empty");
        return List.copyOf(result);
    }

    private static List<GitHubEventAccepted.Repository> optionalRepositories(JsonNode values) {
        if (values.isMissingNode() || values.isNull()) return List.of();
        if (!values.isArray()) throw invalid("repositories must be an array");
        if (values.isEmpty()) return List.of();
        return repositories(values);
    }

    private static GitHubEventAccepted.Repository repository(JsonNode value) {
        if (!value.isObject()) throw invalid("repository object is required");
        return new GitHubEventAccepted.Repository(text(value, "node_id", true),
                positiveLong(value, "id"), text(value, "full_name", true));
    }

    private static Long checkRunPullRequest(JsonNode payload) {
        JsonNode pullRequests = payload.path("check_run").path("pull_requests");
        return pullRequests.isArray() && pullRequests.size() > 0
                ? nullablePositiveLong(pullRequests.get(0), "number") : null;
    }

    private static Map<String, String> strings(JsonNode value) {
        if (!value.isObject()) return Map.of();
        Map<String, String> result = new LinkedHashMap<>();
        value.properties().forEach(entry -> {
            if (entry.getValue().isTextual()) result.put(entry.getKey(), entry.getValue().textValue());
        });
        return Map.copyOf(result);
    }

    private static JsonNode requiredObject(JsonNode parent, String field) {
        JsonNode value = parent.path(field);
        if (!value.isObject()) throw invalid(field + " object is required");
        return value;
    }

    private static long positiveLong(JsonNode parent, String field) {
        Long value = nullablePositiveLong(parent, field);
        if (value == null) throw invalid(field + " must be a positive integer");
        return value;
    }

    private static Long nullablePositiveLong(JsonNode parent, String field) {
        JsonNode value = parent.path(field);
        return value.canConvertToLong() && value.longValue() > 0 ? value.longValue() : null;
    }

    private static String text(JsonNode parent, String field, boolean required) {
        String value = nullableText(parent, field);
        if (required && value == null) throw invalid(field + " is required");
        return value;
    }

    private static String nullableText(JsonNode parent, String field) {
        JsonNode value = parent.path(field);
        return value.isTextual() && !value.textValue().isBlank() ? value.textValue() : null;
    }

    private static void requireJson(String contentType) {
        try {
            if (contentType == null || !MediaType.APPLICATION_JSON.isCompatibleWith(
                    MediaType.parseMediaType(contentType))) {
                throw problem(415, "WEBHOOK_CONTENT_TYPE_REQUIRED",
                        "webhook content type must be application/json");
            }
        } catch (GitHubAppException exception) {
            throw exception;
        } catch (Exception malformed) {
            throw problem(415, "WEBHOOK_CONTENT_TYPE_REQUIRED",
                    "webhook content type must be application/json");
        }
    }

    private static void requireHeader(String value, String header, String pattern) {
        if (value == null || !value.matches(pattern)) {
            throw problem(400, "WEBHOOK_HEADER_REQUIRED", header + " is missing or invalid");
        }
    }

    private static String digest(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static GitHubAppException invalid(String message) {
        return problem(422, "INVALID_WEBHOOK_PAYLOAD", message);
    }

    private static GitHubAppException problem(int status, String code, String message) {
        return new GitHubAppException(status, code, message);
    }

    public enum Status { ACCEPTED, DUPLICATE, IGNORED }

    public record Request(String contentType, String deliveryId, String event, String signature,
                          byte[] rawBody, String clientKey) {
        public Request {
            rawBody = rawBody == null ? null : rawBody.clone();
        }

        @Override
        public byte[] rawBody() {
            return rawBody == null ? null : rawBody.clone();
        }
    }

    public record Receipt(Status status, String deliveryId) { }
}
