package io.springagentops.trace;

import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;

/** Project-scoped immutable Trace storage boundary. */
public interface TraceStore {

    WriteResult write(String projectId, NormalizedTraceWrite write);

    Optional<String> findDigest(String projectId, String traceId, String spanId);

    record NormalizedTraceWrite(
            JsonNode source,
            JsonNode resource,
            JsonNode redactedTrace,
            String digestAlgorithm,
            String traceDigest) {
        public NormalizedTraceWrite {
            source = source.deepCopy();
            resource = resource.deepCopy();
            redactedTrace = redactedTrace.deepCopy();
        }
    }

    record WriteResult(List<SpanResult> spans) {
        public WriteResult {
            spans = List.copyOf(spans);
        }
    }

    record SpanResult(String spanId, Outcome outcome) {
    }

    enum Outcome {
        ACCEPTED,
        DUPLICATE,
        SPAN_CONFLICT
    }
}
