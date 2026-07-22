package io.springagentops.starter.acceptance;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import static org.assertj.core.api.Assertions.assertThat;

final class QuickStartHttpStub implements AutoCloseable {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(3);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Schema TRACE_SCHEMA = loadSchema();

    private final HttpServer server;
    private final ExecutorService executor;
    private final BlockingQueue<RecordedRequest> requests = new LinkedBlockingQueue<>();

    private QuickStartHttpStub(HttpServer server, ExecutorService executor) {
        this.server = server;
        this.executor = executor;
    }

    static QuickStartHttpStub start() throws IOException {
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        HttpServer server = HttpServer.create(new InetSocketAddress(loopback, 0), 0);
        ExecutorService executor = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon(true).name("quickstart-http-stub").factory());
        QuickStartHttpStub stub = new QuickStartHttpStub(server, executor);
        server.createContext("/v1/traces", stub::handle);
        server.setExecutor(executor);
        server.start();
        return stub;
    }

    URI endpoint() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/traces");
    }

    RecordedRequest awaitRequest() {
        try {
            RecordedRequest request = requests.poll(
                    REQUEST_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (request == null) {
                throw new IllegalStateException("HTTP stub did not receive an export request");
            }
            return request;
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for HTTP export");
        }
    }

    List<RecordedRequest> awaitSpanCount(int expectedSpanCount) {
        long deadline = System.nanoTime() + REQUEST_TIMEOUT.toNanos();
        int spanCount = 0;
        List<RecordedRequest> received = new ArrayList<>();
        while (spanCount < expectedSpanCount) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                break;
            }
            try {
                RecordedRequest request = requests.poll(remaining, TimeUnit.NANOSECONDS);
                if (request == null) {
                    break;
                }
                received.add(request);
                JsonNode payload = JSON.readTree(request.body());
                for (JsonNode trace : payload.path("traces")) {
                    spanCount += trace.path("spans").size();
                }
            }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for HTTP exports");
            }
            catch (IOException exception) {
                throw new UncheckedIOException("Cannot parse HTTP stub payload", exception);
            }
        }
        assertThat(spanCount).as("exported Quick Start span count")
                .isGreaterThanOrEqualTo(expectedSpanCount);
        return List.copyOf(received);
    }

    static JsonNode assertSchemaValid(byte[] payload) {
        String json = new String(payload, StandardCharsets.UTF_8);
        var violations = TRACE_SCHEMA.validate(
                json,
                InputFormat.JSON,
                executionContext -> executionContext.executionConfig(
                        configuration -> configuration.formatAssertionsEnabled(true)));
        assertThat(violations).as("001 TraceBatch schema violations").isEmpty();
        try {
            return JSON.readTree(payload);
        }
        catch (IOException exception) {
            throw new UncheckedIOException("Cannot parse HTTP stub payload", exception);
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange; InputStream requestBody = exchange.getRequestBody()) {
            String contentEncoding = exchange.getRequestHeaders()
                    .getFirst("Content-Encoding");
            byte[] wireBody = requestBody.readAllBytes();
            byte[] body = "gzip".equalsIgnoreCase(contentEncoding)
                    ? gunzip(wireBody)
                    : wireBody;
            requests.add(new RecordedRequest(
                    body,
                    contentEncoding,
                    exchange.getRequestHeaders().getFirst(
                            "X-SpringAgentOps-Api-Key") != null,
                    exchange.getRequestHeaders().getFirst("Idempotency-Key"),
                    Thread.currentThread().getName()));
            exchange.sendResponseHeaders(202, -1);
        }
    }

    private static byte[] gunzip(byte[] body) throws IOException {
        try (GZIPInputStream input = new GZIPInputStream(new ByteArrayInputStream(body))) {
            return input.readAllBytes();
        }
    }

    private static Schema loadSchema() {
        String resource = "contracts/001/trace.schema.json";
        try (InputStream input = QuickStartHttpStub.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing contract resource: " + resource);
            }
            JsonNode schema = JSON.readTree(input);
            return SchemaRegistry
                    .withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(schema.toString(), InputFormat.JSON);
        }
        catch (IOException exception) {
            throw new UncheckedIOException("Cannot read TraceBatch schema", exception);
        }
    }

    record RecordedRequest(
            byte[] body,
            String contentEncoding,
            boolean apiKeyHeaderPresent,
            String idempotencyKey,
            String serverThread) {

        RecordedRequest {
            body = body.clone();
        }

        @Override
        public byte[] body() {
            return body.clone();
        }
    }
}
