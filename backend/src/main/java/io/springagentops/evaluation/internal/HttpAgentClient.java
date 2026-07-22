package io.springagentops.evaluation.internal;

import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.evaluation.AgentCallException;
import io.springagentops.evaluation.AgentClient;
import io.springagentops.evaluation.AgentSecretProvider;
import io.springagentops.evaluation.EvaluationOutputStore;

public final class HttpAgentClient implements AgentClient {
    private final HttpClient http;
    private final ObjectMapper json;
    private final AgentSecretProvider secrets;
    private final EvaluationOutputStore outputs;
    private final Clock clock;

    public HttpAgentClient(ObjectMapper json, AgentSecretProvider secrets,
                           EvaluationOutputStore outputs, Clock clock) {
        this(HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build(),
                json, secrets, outputs, clock);
    }

    HttpAgentClient(HttpClient http, ObjectMapper json, AgentSecretProvider secrets,
                    EvaluationOutputStore outputs, Clock clock) {
        this.http = http;
        this.json = json;
        this.secrets = secrets;
        this.outputs = outputs;
        this.clock = clock;
    }

    @Override
    public Response invoke(Request request) throws Exception {
        byte[] body = json.writeValueAsBytes(Map.of(
                "runId", request.runId().toString(), "caseId", request.caseId(),
                "attemptKey", request.attemptKey(), "input", request.input()));
        HttpRequest.Builder builder = HttpRequest.newBuilder(request.endpoint())
                .timeout(request.timeout()).header("Content-Type", "application/json")
                .header("Accept", "application/json").POST(HttpRequest.BodyPublishers.ofByteArray(body));
        char[] secret = request.secretRef() == null ? new char[0] : secrets.resolve(request.secretRef());
        try {
            if (secret.length > 0) builder.header("Authorization", "Bearer " + new String(secret));
        } finally {
            Arrays.fill(secret, '\0');
        }
        long started = clock.millis();
        HttpResponse<InputStream> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (java.net.http.HttpTimeoutException exception) {
            throw new AgentCallException("AGENT_TIMEOUT", "agent deadline exceeded", false);
        } catch (java.io.IOException exception) {
            throw new AgentCallException("AGENT_UNAVAILABLE", "agent connection failed", true);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            response.body().close();
            throw new AgentCallException("AGENT_REJECTED", "agent returned HTTP " + response.statusCode(), false);
        }
        byte[] payload;
        try (InputStream stream = response.body()) {
            payload = stream.readNBytes(request.maxResponseBytes() + 1);
        }
        if (payload.length > request.maxResponseBytes()) {
            throw new AgentCallException("RESPONSE_LIMIT_EXCEEDED", "agent response is too large", false);
        }
        JsonNode root;
        try {
            root = json.readTree(payload);
        } catch (Exception exception) {
            throw new AgentCallException("AGENT_INVALID_RESPONSE", "agent response is not valid JSON", false);
        }
        String reference = outputs.store(request.projectId(), request.runId(), request.caseId(), request.attemptKey(),
                response.headers().firstValue("Content-Type").orElse("application/json"), payload);
        String traceId = text(root, "traceId");
        if (traceId == null) traceId = response.headers().firstValue("Trace-Id").orElse(null);
        return new Response(reference, root.path("output"), traceId,
                Math.max(0, clock.millis() - started), root.path("tokens").asLong(0),
                root.path("costMicros").asLong(0), payload.length);
    }

    private static String text(JsonNode node, String field) {
        String value = node.path(field).asText(null);
        return value == null || value.isBlank() ? null : value;
    }
}
