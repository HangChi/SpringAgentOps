package io.springagentops.evaluation;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

@FunctionalInterface
public interface AgentClient {
    Response invoke(Request request) throws Exception;

    record Request(String projectId, UUID runId, String caseId, String attemptKey, URI endpoint, String secretRef,
                   JsonNode input, Duration timeout, int maxResponseBytes) { }
    record Response(String outputReference, JsonNode evaluatorInput, String traceId,
                    Long durationMs, Long tokens, Long costMicros, int responseBytes,
                    List<EvaluatorInput.ToolCall> toolCalls, Long inputTokens, Long outputTokens,
                    String currency, Long toolErrorCount) {
        public Response(String outputReference, JsonNode evaluatorInput, String traceId,
                        Long durationMs, Long tokens, Long costMicros, int responseBytes,
                        List<EvaluatorInput.ToolCall> toolCalls, Long inputTokens, Long outputTokens,
                        String currency) {
            this(outputReference, evaluatorInput, traceId, durationMs, tokens, costMicros, responseBytes,
                    toolCalls, inputTokens, outputTokens, currency, null);
        }
        public Response(String outputReference, JsonNode evaluatorInput, String traceId,
                        long durationMs, long tokens, long costMicros, int responseBytes) {
            this(outputReference, evaluatorInput, traceId, durationMs, tokens, costMicros, responseBytes,
                    null, null, null, null, null);
        }
    }
}
