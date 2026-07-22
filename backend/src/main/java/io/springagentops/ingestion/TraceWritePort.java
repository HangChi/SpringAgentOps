package io.springagentops.ingestion;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/** Immutable, Project-scoped Trace write boundary implemented by Trace Storage. */
@FunctionalInterface
public interface TraceWritePort {

    TraceWriteResult write(TraceWriteCommand command);

    record TraceWriteCommand(
            String projectId,
            JsonNode source,
            JsonNode resource,
            JsonNode redactedTrace,
            String digestAlgorithm,
            String traceDigest) {
    }

    record TraceWriteResult(List<SpanWriteResult> spans) {
        public TraceWriteResult {
            spans = List.copyOf(spans);
        }
    }

    record SpanWriteResult(String spanId, Outcome outcome, String code) {
    }

    enum Outcome {
        ACCEPTED,
        DUPLICATE,
        SPAN_CONFLICT
    }
}
