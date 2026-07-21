package io.springagentops.sdk.internal;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;

import io.springagentops.sdk.ExportRequest;
import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.TransportException;
import io.springagentops.sdk.TransportResult;

public final class HttpTraceTransport implements TraceTransport {

    private final URI endpoint;
    private final char[] apiKey;
    private final HttpClient client;

    public HttpTraceTransport(URI endpoint, String apiKey) {
        this(
                endpoint,
                apiKey,
                HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build());
    }

    HttpTraceTransport(URI endpoint, String apiKey, HttpClient client) {
        this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey").toCharArray();
        this.client = Objects.requireNonNull(client, "client");
    }

    @Override
    public TransportResult send(ExportRequest request) throws TransportException {
        Objects.requireNonNull(request, "request");
        HttpRequest httpRequest = httpRequest(request);
        try {
            HttpResponse<Void> response = client.send(
                    httpRequest, HttpResponse.BodyHandlers.discarding());
            return TransportResult.status(
                    response.statusCode(), retryAfter(response));
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new TransportException(exception);
        }
        catch (IOException exception) {
            throw new TransportException(exception);
        }
    }

    @Override
    public String toString() {
        return "HttpTraceTransport[endpoint=<redacted>, apiKey=<redacted>]";
    }

    private HttpRequest httpRequest(ExportRequest request) throws TransportException {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                    .header("Content-Type", "application/json")
                    .header("X-SpringAgentOps-Api-Key", new String(apiKey))
                    .header("Idempotency-Key", request.idempotencyKey())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(request.body()));
            if (request.contentEncoding() != null) {
                builder.header("Content-Encoding", request.contentEncoding());
            }
            return builder.build();
        }
        catch (IllegalArgumentException exception) {
            throw new TransportException();
        }
    }

    private static Duration retryAfter(HttpResponse<?> response) {
        return response.headers().firstValue("Retry-After")
                .flatMap(HttpTraceTransport::parseSeconds)
                .orElse(null);
    }

    private static java.util.Optional<Duration> parseSeconds(String value) {
        try {
            long seconds = Long.parseLong(value);
            return seconds < 0
                    ? java.util.Optional.empty()
                    : java.util.Optional.of(Duration.ofSeconds(seconds));
        }
        catch (NumberFormatException | ArithmeticException exception) {
            return java.util.Optional.empty();
        }
    }
}
