package io.springagentops.ingestion;

import com.fasterxml.jackson.databind.JsonNode;

/** Applies the Project policy before any write or event side effect. */
@FunctionalInterface
public interface RedactionPolicyPort {

    Result redact(String projectId, JsonNode normalizedTrace);

    sealed interface Result permits Redacted, Rejected, Unavailable {
    }

    record Redacted(JsonNode trace) implements Result {
        public Redacted {
            trace = trace.deepCopy();
        }

        @Override
        public JsonNode trace() {
            return trace.deepCopy();
        }
    }

    record Rejected(String code) implements Result {
    }

    record Unavailable() implements Result {
    }
}
