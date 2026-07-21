package io.springagentops.sdk.contract;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.zip.GZIPInputStream;

import io.springagentops.sdk.ExportRequest;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.TransportException;
import io.springagentops.sdk.TransportResult;
import io.springagentops.sdk.internal.BatchExportWorker;
import io.springagentops.sdk.internal.BatchLimits;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.ExportOutcome;
import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.RetryPolicy;
import io.springagentops.sdk.internal.TraceBatchAssembler;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class BatchRetryKeepsBytesAndKeyTest {

    private static final Instant SENT_AT = Instant.parse("2026-07-21T00:01:00Z");

    @Test
    void ioFailureRetriesTheSameGzipBodyPayloadAndKey() throws Exception {
        RecordingTransport transport = new RecordingTransport(
                new TransportException(), TransportResult.status(202));

        var result = worker(transport).exportNextBatch(SENT_AT).orElseThrow();

        assertThat(result.outcome()).isEqualTo(ExportOutcome.ACCEPTED);
        assertThat(result.attempts()).isEqualTo(2);
        assertStableGzipRequests(transport.requests());
    }

    @Test
    void http429HonorsRetryAfterAndReusesTheSameRequest() throws Exception {
        RecordingTransport transport = new RecordingTransport(
                TransportResult.status(429, Duration.ofMillis(30)),
                TransportResult.status(202));
        List<Duration> delays = new ArrayList<>();

        var result = worker(transport, delays).exportNextBatch(SENT_AT).orElseThrow();

        assertThat(result.outcome()).isEqualTo(ExportOutcome.ACCEPTED);
        assertThat(delays).containsExactly(Duration.ofMillis(30));
        assertStableGzipRequests(transport.requests());
    }

    @Test
    void http503UsesCappedBackoffAndReusesTheSameRequest() throws Exception {
        RecordingTransport transport = new RecordingTransport(
                TransportResult.status(503),
                TransportResult.status(503),
                TransportResult.status(202));
        List<Duration> delays = new ArrayList<>();

        var result = worker(transport, delays).exportNextBatch(SENT_AT).orElseThrow();

        assertThat(result.outcome()).isEqualTo(ExportOutcome.ACCEPTED);
        assertThat(delays).containsExactly(Duration.ofMillis(25), Duration.ofMillis(40));
        assertStableGzipRequests(transport.requests());
    }

    private static BatchExportWorker worker(RecordingTransport transport) {
        return worker(transport, new ArrayList<>());
    }

    private static BatchExportWorker worker(
            RecordingTransport transport,
            List<Duration> delays) {
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                4, QueueFullPolicy.DROP_OLDEST);
        queue.offer(record());
        TraceBatchAssembler assembler = new TraceBatchAssembler(
                queue,
                new TraceBatchJsonSerializer("spring-agentops-java", "0.0.1"),
                new ResourceIdentity("checkout-agent", "test", Map.of()),
                new FixedIds(),
                new BatchLimits(50, 512));
        return new BatchExportWorker(
                assembler,
                transport,
                new RetryPolicy(3, Duration.ofMillis(25), Duration.ofMillis(40), 0),
                true,
                delays::add);
    }

    private static void assertStableGzipRequests(List<ExportRequest> requests)
            throws IOException {
        assertThat(requests).hasSizeGreaterThan(1);
        ExportRequest first = requests.getFirst();
        assertThat(first.contentEncoding()).isEqualTo("gzip");
        assertThat(gunzip(first.body())).isEqualTo(first.uncompressedPayload());
        for (ExportRequest request : requests) {
            assertThat(request.idempotencyKey()).isEqualTo(first.idempotencyKey());
            assertThat(request.uncompressedPayload()).isEqualTo(first.uncompressedPayload());
            assertThat(request.body()).isEqualTo(first.body());
        }
    }

    private static byte[] gunzip(byte[] bytes) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return gzip.readAllBytes();
        }
    }

    private static CompletedSpanRecord record() {
        CaptureContent content = CaptureContent.notCaptured(RedactionResult.Reason.DISABLED);
        return new CompletedSpanRecord(
                "1".repeat(32),
                "2".repeat(16),
                null,
                "01",
                "MODEL",
                "CLIENT",
                "chat gpt-test",
                Instant.parse("2026-07-21T00:00:00Z"),
                Instant.parse("2026-07-21T00:00:01Z"),
                "OK",
                null,
                Map.of(
                        "gen_ai.operation.name", "chat",
                        "gen_ai.provider.name", "openai",
                        "gen_ai.request.model", "gpt-test"),
                content,
                content);
    }

    private static final class RecordingTransport implements TraceTransport {

        private final Queue<Object> outcomes = new ArrayDeque<>();
        private final List<ExportRequest> requests = new ArrayList<>();

        private RecordingTransport(Object... outcomes) {
            this.outcomes.addAll(List.of(outcomes));
        }

        @Override
        public TransportResult send(ExportRequest request) throws TransportException {
            requests.add(request);
            Object outcome = outcomes.remove();
            if (outcome instanceof TransportException exception) {
                throw exception;
            }
            return (TransportResult) outcome;
        }

        private List<ExportRequest> requests() {
            return List.copyOf(requests);
        }
    }

    private static final class FixedIds implements TelemetryIdGenerator {

        @Override
        public String newTraceId() {
            return "f".repeat(32);
        }

        @Override
        public String newSpanId() {
            return "e".repeat(16);
        }

        @Override
        public String newIdempotencyKey() {
            return "batch-key-0000001";
        }
    }
}
