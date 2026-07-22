package io.springagentops.evaluation;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

@FunctionalInterface
public interface AgentClient {
    Response invoke(Request request) throws Exception;

    record Request(String projectId, UUID runId, String caseId, String attemptKey, URI endpoint, String secretRef,
                   JsonNode input, Duration timeout, int maxResponseBytes) { }
    record Response(String outputReference, JsonNode evaluatorInput, String traceId,
                    long durationMs, long tokens, long costMicros, int responseBytes) { }
}
