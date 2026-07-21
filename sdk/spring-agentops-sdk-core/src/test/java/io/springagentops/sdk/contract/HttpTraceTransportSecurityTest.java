package io.springagentops.sdk.contract;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.springagentops.sdk.ExportRequest;
import io.springagentops.sdk.TransportException;
import io.springagentops.sdk.internal.HttpTraceTransport;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class HttpTraceTransportSecurityTest {

    private static final String API_KEY = "api-key-canary-123456789";

    @Test
    void sendsRequiredHeadersButNeverFollowsRedirects() throws Exception {
        AtomicInteger redirectedRequests = new AtomicInteger();
        HttpServer redirectTarget = server(exchange -> {
            redirectedRequests.incrementAndGet();
            respond(exchange, 202);
        });
        AtomicReference<String> receivedApiKey = new AtomicReference<>();
        AtomicReference<String> receivedIdempotencyKey = new AtomicReference<>();
        AtomicReference<String> receivedEncoding = new AtomicReference<>();
        AtomicReference<byte[]> receivedBody = new AtomicReference<>();
        HttpServer origin = server(exchange -> {
            receivedApiKey.set(exchange.getRequestHeaders()
                    .getFirst("X-SpringAgentOps-Api-Key"));
            receivedIdempotencyKey.set(exchange.getRequestHeaders()
                    .getFirst("Idempotency-Key"));
            receivedEncoding.set(exchange.getRequestHeaders()
                    .getFirst("Content-Encoding"));
            receivedBody.set(exchange.getRequestBody().readAllBytes());
            exchange.getResponseHeaders().add(
                    "Location", endpoint(redirectTarget).toString());
            respond(exchange, 307);
        });

        try {
            byte[] uncompressed = "{\"trace\":true}".getBytes(StandardCharsets.UTF_8);
            byte[] body = "compressed-body".getBytes(StandardCharsets.UTF_8);
            var result = new HttpTraceTransport(endpoint(origin), API_KEY).send(
                    new ExportRequest(
                            "batch-key-0000001", uncompressed, body, "gzip"));

            assertThat(result.statusCode()).isEqualTo(307);
            assertThat(receivedApiKey).hasValue(API_KEY);
            assertThat(receivedIdempotencyKey).hasValue("batch-key-0000001");
            assertThat(receivedEncoding).hasValue("gzip");
            assertThat(receivedBody.get()).isEqualTo(body);
            assertThat(redirectedRequests).hasValue(0);
        }
        finally {
            origin.stop(0);
            redirectTarget.stop(0);
        }
    }

    @Test
    void transportFailuresAndStringRepresentationNeverRevealTheApiKey()
            throws IOException {
        HttpServer stopped = server(exchange -> respond(exchange, 202));
        URI endpoint = endpoint(stopped);
        stopped.stop(0);
        HttpTraceTransport transport = new HttpTraceTransport(endpoint, API_KEY);

        assertThat(transport.toString()).doesNotContain(API_KEY);
        assertThatThrownBy(() -> transport.send(new ExportRequest(
                "batch-key-0000001",
                "{}".getBytes(StandardCharsets.UTF_8),
                "{}".getBytes(StandardCharsets.UTF_8),
                null)))
                .isInstanceOf(TransportException.class)
                .hasMessage("ST_EXPORT_IO")
                .satisfies(failure -> assertThat(stack(failure)).doesNotContain(API_KEY));
    }

    private static HttpServer server(ExchangeHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ingestion", exchange -> handler.handle(exchange));
        server.start();
        return server;
    }

    private static URI endpoint(HttpServer server) {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort()
                + "/ingestion");
    }

    private static void respond(HttpExchange exchange, int status) throws IOException {
        exchange.sendResponseHeaders(status, -1);
        exchange.close();
    }

    private static String stack(Throwable failure) {
        StringBuilder value = new StringBuilder();
        for (Throwable current = failure; current != null; current = current.getCause()) {
            value.append(current).append('\n');
        }
        return value.toString();
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
