package io.springagentops.github;

import java.time.Clock;
import java.time.Duration;

import org.springframework.scheduling.annotation.Scheduled;

public final class PrCheckJobPump {
    private final PrCheckStore store;
    private final PrCheckOrchestrator orchestrator;
    private final Clock clock;
    private final int batchSize;

    public PrCheckJobPump(
            PrCheckStore store, PrCheckOrchestrator orchestrator, Clock clock, int batchSize) {
        this.store = store;
        this.orchestrator = orchestrator;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${springagentops.github.pr-check-poll-interval:PT5S}")
    public int runOnce() {
        var now = clock.instant();
        int completed = 0;
        for (PrCheckExecution execution : store.claimRecoverable(
                batchSize, now, now.plus(Duration.ofSeconds(30)))) {
            try {
                orchestrator.refresh(execution.id());
                completed++;
            } catch (RuntimeException ignored) {
                // The lease expires and the persistent execution is retried.
            }
        }
        return completed;
    }
}
