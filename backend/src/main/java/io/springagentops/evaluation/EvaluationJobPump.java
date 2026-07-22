package io.springagentops.evaluation;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PreDestroy;

import io.springagentops.evaluation.internal.JdbcEvaluationWorker;
import org.springframework.scheduling.annotation.Scheduled;

public final class EvaluationJobPump {
    private final JdbcEvaluationWorker worker;
    private final int capacity;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final ExecutorService executor;

    public EvaluationJobPump(JdbcEvaluationWorker worker, int capacity) {
        this.worker = worker;
        this.capacity = capacity;
        this.executor = Executors.newFixedThreadPool(capacity,
                Thread.ofPlatform().name("evaluation-worker-", 0).factory());
    }

    @Scheduled(fixedDelayString = "${springagentops.evaluation.poll-delay-ms:250}")
    public void drainAvailableWork() {
        int available = Math.max(0, capacity - inFlight.get());
        for (int submitted = 0; submitted < available; submitted++) {
            if (inFlight.incrementAndGet() > capacity) {
                inFlight.decrementAndGet();
                break;
            }
            executor.execute(() -> {
                try {
                    worker.processNext();
                } finally {
                    inFlight.decrementAndGet();
                }
            });
        }
    }

    @PreDestroy
    public void close() { executor.shutdown(); }
}
