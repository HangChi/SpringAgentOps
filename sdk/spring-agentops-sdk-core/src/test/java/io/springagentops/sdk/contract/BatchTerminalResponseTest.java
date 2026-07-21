package io.springagentops.sdk.contract;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.TelemetryIdGenerator;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

final class BatchTerminalResponseTest {

    private static final Instant SENT_AT = Instant.parse("2026-07-21T00:01:00Z");

    @Test
    void partialResponseIsTerminalWithoutReplayingTheWholeBatch() {
        AtomicInteger calls = new AtomicInteger();
        BatchExportWorker worker = worker(() -> {
            calls.incrementAndGet();
            return TransportResult.status(207);
        });

        var result = worker.exportNextBatch(SENT_AT).orElseThrow();

        assertThat(result.outcome()).isEqualTo(ExportOutcome.PARTIAL);
        assertThat(result.attempts()).isEqualTo(1);
        assertThat(result.statusCode()).isEqualTo(207);
        assertThat(calls).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 409, 413, 415, 500})
    void terminalHttpResponsesAreNeverRetried(int statusCode) {
        AtomicInteger calls = new AtomicInteger();
        BatchExportWorker worker = worker(() -> {
            calls.incrementAndGet();
            return TransportResult.status(statusCode);
        });

        var result = worker.exportNextBatch(SENT_AT).orElseThrow();

        assertThat(result.outcome()).isEqualTo(ExportOutcome.TERMINAL);
        assertThat(result.attempts()).isEqualTo(1);
        assertThat(result.statusCode()).isEqualTo(statusCode);
        assertThat(calls).hasValue(1);
    }

    @Test
    void retryableResponseBecomesTerminalAfterTheBoundedAttemptCount() {
        AtomicInteger calls = new AtomicInteger();
        BatchExportWorker worker = worker(() -> {
            calls.incrementAndGet();
            return TransportResult.status(503);
        });

        var result = worker.exportNextBatch(SENT_AT).orElseThrow();

        assertThat(result.outcome()).isEqualTo(ExportOutcome.TERMINAL);
        assertThat(result.attempts()).isEqualTo(3);
        assertThat(result.statusCode()).isEqualTo(503);
        assertThat(calls).hasValue(3);
    }

    private static BatchExportWorker worker(StatusTransport transport) {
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
                request -> transport.send(),
                new RetryPolicy(3, Duration.ofMillis(10), Duration.ofMillis(20), 0),
                false,
                ignored -> { });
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

    @FunctionalInterface
    private interface StatusTransport {
        TransportResult send();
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
