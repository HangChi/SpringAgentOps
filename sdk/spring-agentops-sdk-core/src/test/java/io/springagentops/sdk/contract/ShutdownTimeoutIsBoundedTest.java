package io.springagentops.sdk.contract;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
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
import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.QueueState;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.RetryPolicy;
import io.springagentops.sdk.internal.TelemetryRuntime;
import io.springagentops.sdk.internal.TraceBatchAssembler;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class ShutdownTimeoutIsBoundedTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-07-22T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void closeDrainsQueuedRecordsAndIsIdempotent() {
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                8, QueueFullPolicy.DROP_OLDEST);
        RecordingTransport transport = new RecordingTransport();
        TelemetryRuntime runtime = runtime(
                queue, transport, new BatchLimits(50, 512), Duration.ofSeconds(1));
        queue.offer(record('1'));
        queue.offer(record('2'));

        runtime.start();
        runtime.close();
        int callsAfterFirstClose = transport.calls.get();
        runtime.close();

        assertThat(queue.state()).isEqualTo(QueueState.CLOSED);
        assertThat(queue.size()).isZero();
        assertThat(callsAfterFirstClose).isEqualTo(1);
        assertThat(transport.calls).hasValue(callsAfterFirstClose);
    }

    @Test
    void closeReturnsAtDeadlineAndCountsQueuedDeferredAndInFlightRecords()
            throws Exception {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                8, QueueFullPolicy.DROP_OLDEST, meters);
        BlockingTransport transport = new BlockingTransport();
        TelemetryRuntime runtime = runtime(
                queue, transport, new BatchLimits(1, 512), Duration.ofMillis(50));
        queue.offer(record('1'));
        queue.offer(record('2'));
        queue.offer(record('3'));
        runtime.start();
        assertThat(transport.entered.await(1, TimeUnit.SECONDS)).isTrue();

        long startedAt = System.nanoTime();
        runtime.close();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
        double dropsAfterFirstClose = shutdownDrops(meters);
        runtime.close();

        assertThat(elapsed).isLessThan(Duration.ofSeconds(1));
        assertThat(queue.state()).isEqualTo(QueueState.CLOSED);
        assertThat(queue.size()).isZero();
        assertThat(dropsAfterFirstClose).isEqualTo(3);
        assertThat(shutdownDrops(meters)).isEqualTo(dropsAfterFirstClose);
        assertThat(transport.calls).hasValue(1);
    }

    private static TelemetryRuntime runtime(
            BoundedTelemetryQueue queue,
            TraceTransport transport,
            BatchLimits limits,
            Duration shutdownTimeout) {
        TraceBatchAssembler assembler = new TraceBatchAssembler(
                queue,
                new TraceBatchJsonSerializer("spring-agentops-java", "0.0.1"),
                new ResourceIdentity("checkout-agent", "test", Map.of()),
                new FixedIds(),
                limits);
        BatchExportWorker worker = new BatchExportWorker(
                assembler,
                transport,
                new RetryPolicy(
                        1, Duration.ofMillis(10), Duration.ofMillis(10), 0),
                false,
                ignored -> {
                });
        return new TelemetryRuntime(
                queue, worker, Duration.ofHours(1), shutdownTimeout, CLOCK);
    }

    private static double shutdownDrops(SimpleMeterRegistry meters) {
        return meters.get("springagentops.queue.dropped")
                .tags("policy", "DROP_OLDEST", "reason", "SHUTDOWN_TIMEOUT")
                .counter()
                .count();
    }

    private static CompletedSpanRecord record(char id) {
        CaptureContent content = CaptureContent.notCaptured(
                RedactionResult.Reason.DISABLED);
        return new CompletedSpanRecord(
                String.valueOf(id).repeat(32),
                String.valueOf(id).repeat(16),
                null,
                "01",
                "MODEL",
                "CLIENT",
                "chat test",
                Instant.parse("2026-07-22T00:00:00Z"),
                Instant.parse("2026-07-22T00:00:01Z"),
                "OK",
                null,
                Map.of(
                        "gen_ai.operation.name", "chat",
                        "gen_ai.provider.name", "test",
                        "gen_ai.request.model", "test"),
                content,
                content);
    }

    private static final class RecordingTransport implements TraceTransport {

        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public TransportResult send(ExportRequest request) {
            calls.incrementAndGet();
            return TransportResult.status(202);
        }
    }

    private static final class BlockingTransport implements TraceTransport {

        private final CountDownLatch entered = new CountDownLatch(1);
        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public TransportResult send(ExportRequest request) throws TransportException {
            calls.incrementAndGet();
            entered.countDown();
            try {
                new CountDownLatch(1).await();
                throw new AssertionError("blocking transport unexpectedly resumed");
            }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new TransportException(exception);
            }
        }
    }

    private static final class FixedIds implements TelemetryIdGenerator {

        private final AtomicInteger batches = new AtomicInteger();

        @Override
        public String newTraceId() {
            return "a".repeat(32);
        }

        @Override
        public String newSpanId() {
            return "b".repeat(16);
        }

        @Override
        public String newIdempotencyKey() {
            return "batch-key-" + String.format("%06d", batches.incrementAndGet());
        }
    }
}
