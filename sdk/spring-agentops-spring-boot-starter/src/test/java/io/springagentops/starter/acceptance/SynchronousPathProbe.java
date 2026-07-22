package io.springagentops.starter.acceptance;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.springagentops.sdk.ExportRequest;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.TransportException;
import io.springagentops.sdk.TransportResult;
import io.springagentops.sdk.internal.BatchExportWorker;
import io.springagentops.sdk.internal.BatchLimits;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.RetryPolicy;
import io.springagentops.sdk.internal.TelemetryRuntime;
import io.springagentops.sdk.internal.TraceBatchAssembler;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import io.springagentops.springai.observation.ChatModelObservationHandler;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.observation.ChatModelObservationDocumentation;
import org.springframework.ai.chat.observation.DefaultChatModelObservationConvention;
import org.springframework.ai.chat.prompt.DefaultChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

final class SynchronousPathProbe {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-07-22T00:00:00Z"), ZoneOffset.UTC);
    private static final TelemetryIdGenerator IDS = new FixedIds();
    private static final DefaultChatModelObservationConvention CONVENTION =
            new DefaultChatModelObservationConvention();

    private SynchronousPathProbe() {
    }

    static Measurement measure(int warmupIterations, int sampleCount) {
        ObservationRegistry baseline = ObservationRegistry.create();
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                warmupIterations + sampleCount + 1, QueueFullPolicy.DROP_OLDEST);
        ObservationRegistry instrumented = ObservationRegistry.create();
        instrumented.observationConfig().observationHandler(
                new ChatModelObservationHandler(queue, IDS, CLOCK));

        for (int iteration = 0; iteration < warmupIterations; iteration++) {
            observe(baseline);
            observe(instrumented);
        }

        long[] incremental = new long[sampleCount];
        for (int sample = 0; sample < sampleCount; sample++) {
            long baselineNanos;
            long instrumentedNanos;
            if ((sample & 1) == 0) {
                baselineNanos = observe(baseline);
                instrumentedNanos = observe(instrumented);
            }
            else {
                instrumentedNanos = observe(instrumented);
                baselineNanos = observe(baseline);
            }
            incremental[sample] = Math.max(0L, instrumentedNanos - baselineNanos);
        }
        Arrays.sort(incremental);
        return new Measurement(
                sampleCount,
                nearestRank(incremental, 0.95),
                nearestRank(incremental, 0.99));
    }

    static BlockingResult probeBlockedTransport() throws Exception {
        BlockingTransport transport = new BlockingTransport();
        BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                16, QueueFullPolicy.DROP_OLDEST);
        TraceBatchAssembler assembler = new TraceBatchAssembler(
                queue,
                new TraceBatchJsonSerializer("springagentops-java", "0.0.1"),
                new ResourceIdentity("acceptance-service", "test", Map.of()),
                IDS,
                new BatchLimits(4, 16));
        BatchExportWorker worker = new BatchExportWorker(
                assembler,
                transport,
                new RetryPolicy(1, Duration.ofMillis(10), Duration.ofMillis(10), 0),
                true,
                delay -> {
                });
        TelemetryRuntime runtime = new TelemetryRuntime(
                queue, worker, Duration.ofMillis(1), Duration.ofSeconds(1), Clock.systemUTC());
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(
                new ChatModelObservationHandler(queue, IDS, CLOCK));
        ExecutorService business = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().name("acceptance-business").factory());

        runtime.start();
        try {
            observe(registry);
            if (!transport.entered.await(2, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Transport worker did not enter blocking probe");
            }

            Future<String> completion = business.submit(() -> {
                String thread = Thread.currentThread().getName();
                observe(registry);
                return thread;
            });
            boolean completedWithinBudget;
            String businessThread;
            try {
                businessThread = completion.get(250, TimeUnit.MILLISECONDS);
                completedWithinBudget = true;
            }
            catch (TimeoutException exception) {
                completion.cancel(true);
                businessThread = "acceptance-business-timeout";
                completedWithinBudget = false;
            }
            return new BlockingResult(
                    completedWithinBudget,
                    businessThread,
                    transport.thread.get());
        }
        finally {
            transport.release.countDown();
            business.shutdownNow();
            runtime.close();
        }
    }

    private static long observe(ObservationRegistry registry) {
        ChatModelObservationContext context = context();
        long startedAt = System.nanoTime();
        Observation observation = ChatModelObservationDocumentation.CHAT_MODEL_OPERATION
                .observation(null, CONVENTION, () -> context, registry)
                .start();
        observation.stop();
        return System.nanoTime() - startedAt;
    }

    private static ChatModelObservationContext context() {
        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel("acceptance-model");
        ChatModelObservationContext context = ChatModelObservationContext.builder()
                .prompt(new Prompt("performance-canary", options))
                .provider("acceptance")
                .build();
        context.setResponse(new ChatResponse(
                List.of(new Generation(new AssistantMessage("performance-result-canary"))),
                ChatResponseMetadata.builder().model("acceptance-model").build()));
        return context;
    }

    private static long nearestRank(long[] sorted, double percentile) {
        int index = Math.max(0, (int) Math.ceil(percentile * sorted.length) - 1);
        return sorted[index];
    }

    record Measurement(int sampleCount, long p95Nanos, long p99Nanos) {
    }

    record BlockingResult(
            boolean businessCompletedWithinBudget,
            String businessThread,
            String transportThread) {
    }

    private static final class BlockingTransport implements TraceTransport {

        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final AtomicReference<String> thread = new AtomicReference<>();

        @Override
        public TransportResult send(ExportRequest request) throws TransportException {
            thread.compareAndSet(null, Thread.currentThread().getName());
            entered.countDown();
            try {
                if (!release.await(2, TimeUnit.SECONDS)) {
                    throw new TransportException();
                }
            }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new TransportException(exception);
            }
            return TransportResult.status(202);
        }
    }

    private static final class FixedIds implements TelemetryIdGenerator {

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
            return "acceptance-batch-key";
        }
    }
}
