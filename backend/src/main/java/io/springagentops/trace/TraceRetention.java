package io.springagentops.trace;

import java.time.Instant;

/** Public trace-module port for bounded, project-scoped retention. */
public interface TraceRetention {

    Result deleteExpiredTraces(String projectId, Instant cutoff, int batchSize);

    Result deleteExpiredContent(String projectId, Instant cutoff, int batchSize);

    interface Result {

        int selected();

        int deleted();

        int retryScheduled();
    }
}
