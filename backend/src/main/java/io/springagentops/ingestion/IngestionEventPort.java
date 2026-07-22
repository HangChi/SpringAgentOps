package io.springagentops.ingestion;

/** Publishes only safe summaries after a successful write. */
@FunctionalInterface
public interface IngestionEventPort {

    void traceAccepted(TraceAccepted event);

    record TraceAccepted(
            String projectId,
            String traceId,
            int acceptedSpans,
            int duplicateSpans) {
    }
}
