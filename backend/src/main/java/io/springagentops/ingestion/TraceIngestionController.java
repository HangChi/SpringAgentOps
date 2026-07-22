package io.springagentops.ingestion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.micrometer.core.instrument.MeterRegistry;
import io.springagentops.ingestion.IdempotencyPort.Conflict;
import io.springagentops.ingestion.IdempotencyPort.Pending;
import io.springagentops.ingestion.IdempotencyPort.Replay;
import io.springagentops.ingestion.IdempotencyPort.Reserved;
import io.springagentops.ingestion.RedactionPolicyPort.Redacted;
import io.springagentops.ingestion.RedactionPolicyPort.Rejected;
import io.springagentops.ingestion.RedactionPolicyPort.Unavailable;
import io.springagentops.ingestion.TraceWritePort.Outcome;
import io.springagentops.ingestion.internal.BoundedJsonParser;
import io.springagentops.ingestion.internal.BoundedJsonParser.JsonLimitException;
import io.springagentops.ingestion.internal.BoundedRequestBodyReader;
import io.springagentops.ingestion.internal.BoundedRequestBodyReader.MalformedGzipException;
import io.springagentops.ingestion.internal.BoundedRequestBodyReader.PayloadTooLargeException;
import io.springagentops.ingestion.internal.TraceContractValidator;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** HTTP trust boundary for the version 1 Trace Batch contract. */
@RestController
public final class TraceIngestionController {

    public static final String PATH = "/api/v1/ingestion/traces:batch";
    private static final String API_KEY_HEADER = "X-SpringAgentOps-Api-Key";
    private static final String REQUEST_ID_HEADER = "X-Request-Id";

    private final ProjectKeyAuthenticator authenticator;
    private final RateLimitPort rateLimit;
    private final IdempotencyPort idempotency;
    private final RedactionPolicyPort redaction;
    private final TraceWritePort traceWrite;
    private final IngestionEventPort events;
    private final MeterRegistry meters;
    private final IngestionProperties properties;
    private final ObjectMapper json;
    private final TraceContractValidator contract;
    private final BoundedRequestBodyReader bodyReader;
    private final BoundedJsonParser bodyParser;

    public TraceIngestionController(
            ProjectKeyAuthenticator authenticator,
            RateLimitPort rateLimit,
            IdempotencyPort idempotency,
            RedactionPolicyPort redaction,
            TraceWritePort traceWrite,
            IngestionEventPort events,
            MeterRegistry meters,
            IngestionProperties properties,
            ObjectMapper json) {
        this.authenticator = authenticator;
        this.rateLimit = rateLimit;
        this.idempotency = idempotency;
        this.redaction = redaction;
        this.traceWrite = traceWrite;
        this.events = events;
        this.meters = meters;
        this.properties = properties;
        this.json = json;
        this.contract = new TraceContractValidator(json);
        this.bodyReader = new BoundedRequestBodyReader(properties);
        this.bodyParser = new BoundedJsonParser(properties);
    }

    @PostMapping(path = PATH)
    ResponseEntity<?> ingest(
            @RequestHeader(name = API_KEY_HEADER, required = false) String rawApiKey,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        String requestId = UUID.randomUUID().toString();
        Optional<ProjectKeyAuthenticator.AuthenticatedProject> project;
        try {
            project = rawApiKey == null || rawApiKey.isBlank()
                    ? Optional.empty()
                    : authenticator.authenticate(rawApiKey);
        }
        catch (RuntimeException exception) {
            return problem(
                    500, "internal-error", "Internal server error", "INTERNAL_ERROR",
                    "The request could not be processed", requestId, List.of());
        }
        if (project == null || project.isEmpty()) {
            return problem(
                    401, "unauthorized", "Unauthorized", "UNAUTHORIZED",
                    "The Project API Key is missing, invalid, or revoked",
                    requestId, List.of());
        }
        if (!MediaType.APPLICATION_JSON.isCompatibleWith(mediaType(request.getContentType()))) {
            return problem(
                    415, "unsupported-media-type", "Unsupported media type",
                    "UNSUPPORTED_MEDIA_TYPE", "Content-Type must be application/json",
                    requestId, List.of());
        }
        String encoding = request.getHeader("Content-Encoding");
        if (encoding != null && !encoding.isBlank() && !"gzip".equalsIgnoreCase(encoding)) {
            return problem(
                    415, "unsupported-content-encoding", "Unsupported content encoding",
                    "UNSUPPORTED_CONTENT_ENCODING", "Content-Encoding must be gzip or omitted",
                    requestId, List.of());
        }
        if (idempotencyKey == null
                || !idempotencyKey.matches("^[A-Za-z0-9._:-]{16,128}$")) {
            return problem(
                    400, "invalid-idempotency-key", "Invalid request",
                    "INVALID_IDEMPOTENCY_KEY", "Idempotency-Key is missing or invalid",
                    requestId, List.of(new ItemError(
                            "INVALID_IDEMPOTENCY_KEY",
                            "Idempotency-Key must contain 16 to 128 safe characters",
                            "")));
        }

        RateLimitPort.Decision admission;
        try {
            admission = rateLimit.check(project.orElseThrow());
        }
        catch (RuntimeException exception) {
            return problem(
                    500, "internal-error", "Internal server error", "INTERNAL_ERROR",
                    "The request could not be processed", requestId, List.of());
        }
        if (!admission.permitted()) {
            return problem(
                    429, "rate-limit-exceeded", "Rate limit exceeded",
                    "RATE_LIMIT_EXCEEDED", "The Project ingestion quota was exceeded",
                    requestId, List.of(), admission.retryAfterSeconds());
        }

        byte[] body;
        JsonNode batch;
        try {
            body = bodyReader.read(request, "gzip".equalsIgnoreCase(encoding));
            batch = bodyParser.parse(body, json);
        }
        catch (PayloadTooLargeException exception) {
            return problem(
                    413, "payload-too-large", "Payload too large", exception.code(),
                    "The request exceeds a fixed ingestion size limit",
                    requestId, List.of());
        }
        catch (JsonLimitException | StreamConstraintsException exception) {
            return problem(
                    413, "json-limit-exceeded", "JSON limit exceeded",
                    "JSON_LIMIT_EXCEEDED",
                    "The request exceeds a fixed JSON depth or token limit",
                    requestId, List.of());
        }
        catch (MalformedGzipException exception) {
            return problem(
                    400, "invalid-gzip", "Invalid gzip payload", "INVALID_GZIP",
                    "The gzip request body could not be decompressed",
                    requestId, List.of());
        }
        catch (JsonProcessingException exception) {
            return problem(
                    400, "invalid-json", "Invalid JSON", "INVALID_JSON",
                    "The request body is not one complete JSON value", requestId, List.of());
        }
        catch (IOException exception) {
            return problem(
                    400, "invalid-json", "Invalid JSON", "INVALID_JSON",
                    "The request body could not be read", requestId, List.of());
        }

        List<TraceContractValidator.Violation> envelopeFailures =
                contract.validateBatchEnvelope(batch);
        List<ItemError> envelopeErrors = envelopeFailures.stream()
                .map(TraceIngestionController::itemError)
                .limit(32)
                .toList();
        if (!envelopeErrors.isEmpty()) {
            return problem(
                    400, "invalid-batch", "Invalid Trace batch", "INVALID_BATCH",
                    "The Trace batch envelope violates schema version 1.0.0",
                    requestId, envelopeErrors);
        }

        List<ItemError> batchSemanticErrors = contract.validateBatchSemantics(batch).stream()
                .map(TraceIngestionController::itemError)
                .limit(32)
                .toList();
        if (!batchSemanticErrors.isEmpty()) {
            String code = batchSemanticErrors.getFirst().code();
            return problem(
                    400, "invalid-batch-semantics", "Invalid Trace batch", code,
                    "The Trace batch violates a fixed semantic limit",
                    requestId, batchSemanticErrors);
        }

        String digest = digest(canonicalBytes(batch));
        IdempotencyPort.Reservation reservation = idempotency.reserve(
                project.orElseThrow().projectId(),
                idempotencyKey,
                digest,
                properties.idempotencyRetention(),
                properties.idempotencyLease());
        if (reservation instanceof Conflict) {
            return problem(
                    409, "idempotency-key-reused", "Idempotency key reused",
                    "IDEMPOTENCY_KEY_REUSED",
                    "The Idempotency-Key is already bound to a different request payload",
                    requestId, List.of());
        }
        if (reservation instanceof Replay replay) {
            return replay(replay.response());
        }
        if (reservation instanceof Pending pending) {
            try {
                IdempotencyPort.StoredResponse completed = pending.response()
                        .toCompletableFuture()
                        .get(properties.replayWait().toMillis(), TimeUnit.MILLISECONDS);
                recordMetric(completed.status(), "REPLAY");
                return replay(completed);
            }
            catch (TimeoutException exception) {
                return problem(
                        503, "idempotency-pending", "Ingestion temporarily unavailable",
                        "IDEMPOTENCY_PENDING", "A matching request is still being processed",
                        requestId, List.of(), 1);
            }
            catch (ExecutionException exception) {
                return problem(
                        503, "idempotency-retry", "Ingestion temporarily unavailable",
                        "IDEMPOTENCY_RETRY", "The matching request did not complete",
                        requestId, List.of(), 1);
            }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return problem(
                        503, "idempotency-interrupted", "Ingestion temporarily unavailable",
                        "IDEMPOTENCY_INTERRUPTED", "Waiting for the matching request was interrupted",
                        requestId, List.of(), 1);
            }
        }
        String reservationId = ((Reserved) reservation).reservationId();
        try {
            IngestionResponse response = processBatch(
                    project.orElseThrow().projectId(), requestId, batch);
            int status = response.summary().rejectedTraces() > 0
                    || response.summary().rejectedSpans() > 0 ? 207 : 202;
            byte[] responseBody = json.writeValueAsBytes(response);
            idempotency.complete(
                    reservationId,
                    new IdempotencyPort.StoredResponse(
                            status, MediaType.APPLICATION_JSON_VALUE, requestId, responseBody));
            recordMetric(status, status == 207 ? "PARTIAL" : "ACCEPTED");
            return ResponseEntity.status(status)
                    .header(REQUEST_ID_HEADER, requestId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(response);
        }
        catch (PolicyUnavailableException exception) {
            idempotency.abandon(reservationId);
            return problem(
                    503, "redaction-policy-unavailable", "Ingestion temporarily unavailable",
                    "REDACTION_POLICY_UNAVAILABLE",
                    "The Project redaction policy is temporarily unavailable",
                    requestId, List.of(), 1);
        }
        catch (RuntimeException | JsonProcessingException exception) {
            idempotency.abandon(reservationId);
            return problem(
                    500, "internal-error", "Internal server error", "INTERNAL_ERROR",
                    "The request could not be processed",
                    requestId, List.of());
        }
    }

    private IngestionResponse processBatch(String projectId, String requestId, JsonNode batch) {
        List<TraceResult> traces = new ArrayList<>();
        for (int traceIndex = 0; traceIndex < batch.path("traces").size(); traceIndex++) {
            JsonNode trace = batch.path("traces").path(traceIndex);
            traces.add(processTrace(projectId, traceIndex, batch, trace));
        }
        return new IngestionResponse(requestId, "1.0.0", summary(traces), traces);
    }

    private TraceResult processTrace(
            String projectId, int traceIndex, JsonNode batch, JsonNode trace) {
        List<TraceContractValidator.Violation> traceFailures = new ArrayList<>(
                contract.validateTraceEnvelope(trace, traceIndex));
        if (!traceFailures.isEmpty()) {
            return rejectedTrace(traceIndex, trace, traceFailures);
        }

        List<SpanResult> spanResults = new ArrayList<>();
        ArrayNode acceptedSpanNodes = json.createArrayNode();
        for (int spanIndex = 0; spanIndex < trace.path("spans").size(); spanIndex++) {
            JsonNode span = trace.path("spans").path(spanIndex);
            List<TraceContractValidator.Violation> spanFailures = new ArrayList<>(
                    contract.validateSpan(span, traceIndex, spanIndex));
            spanFailures.addAll(contract.validateSpanSemantics(span, traceIndex, spanIndex));
            if (spanFailures.isEmpty()) {
                acceptedSpanNodes.add(span.deepCopy());
            }
            else {
                spanResults.add(new SpanResult(
                        spanIndex,
                        validSpanId(span.path("spanId").asText())
                                ? span.path("spanId").asText() : null,
                        "REJECTED",
                        spanFailures.stream().map(TraceIngestionController::itemError)
                                .limit(32).toList()));
            }
        }
        traceFailures = new ArrayList<>(contract.validateTraceSemantics(trace, traceIndex));
        if (!traceFailures.isEmpty()) {
            for (int spanIndex = 0; spanIndex < trace.path("spans").size(); spanIndex++) {
                int current = spanIndex;
                if (spanResults.stream().anyMatch(result -> result.index() == current)) {
                    continue;
                }
                JsonNode span = trace.path("spans").path(spanIndex);
                spanResults.add(new SpanResult(
                        spanIndex,
                        validSpanId(span.path("spanId").asText())
                                ? span.path("spanId").asText() : null,
                        "REJECTED",
                        List.of()));
            }
            spanResults.sort(java.util.Comparator.comparingInt(SpanResult::index));
            return new TraceResult(
                    traceIndex,
                    validTraceId(trace.path("traceId").asText())
                            ? trace.path("traceId").asText() : null,
                    "REJECTED",
                    0,
                    0,
                    spanResults.size(),
                    spanResults,
                    traceFailures.stream().map(TraceIngestionController::itemError)
                            .limit(32).toList());
        }
        if (acceptedSpanNodes.isEmpty()) {
            return new TraceResult(
                    traceIndex,
                    validTraceId(trace.path("traceId").asText())
                            ? trace.path("traceId").asText() : null,
                    "REJECTED",
                    0,
                    0,
                    spanResults.size(),
                    spanResults,
                    List.of(new ItemError(
                            "TRACE_HAS_NO_ACCEPTED_SPANS",
                            "the trace contains no acceptable span",
                            "/traces/" + traceIndex + "/spans")));
        }

        ObjectNode writableTrace = trace.deepCopy();
        writableTrace.set("spans", acceptedSpanNodes);
        RedactionPolicyPort.Result redactionResult = redaction.redact(projectId, writableTrace);
        if (redactionResult instanceof Unavailable) {
            throw new PolicyUnavailableException();
        }
        if (redactionResult instanceof Rejected rejectedByPolicy) {
            String code = rejectedByPolicy.code() != null
                    && rejectedByPolicy.code().matches("^[A-Z][A-Z0-9_]{0,127}$")
                    ? rejectedByPolicy.code() : "REDACTION_REJECTED";
            List<SpanResult> rejectedSpans = new ArrayList<>(spanResults);
            for (int spanIndex = 0; spanIndex < trace.path("spans").size(); spanIndex++) {
                int current = spanIndex;
                if (rejectedSpans.stream().anyMatch(result -> result.index() == current)) {
                    continue;
                }
                rejectedSpans.add(new SpanResult(
                        spanIndex,
                        trace.path("spans").path(spanIndex).path("spanId").asText(),
                        "REJECTED",
                        List.of(new ItemError(
                                code,
                                "The Project redaction policy rejected this trace",
                                "/traces/" + traceIndex + "/spans/" + spanIndex))));
            }
            rejectedSpans.sort(java.util.Comparator.comparingInt(SpanResult::index));
            return new TraceResult(
                    traceIndex,
                    trace.path("traceId").asText(),
                    "REJECTED",
                    0,
                    0,
                    rejectedSpans.size(),
                    rejectedSpans,
                    List.of(new ItemError(
                            code,
                            "The Project redaction policy rejected this trace",
                            "/traces/" + traceIndex)));
        }
        Redacted redacted = (Redacted) redactionResult;
        TraceWritePort.TraceWriteResult writeResult = traceWrite.write(
                new TraceWritePort.TraceWriteCommand(
                        projectId,
                        batch.path("source").deepCopy(),
                        batch.path("resource").deepCopy(),
                        redacted.trace(),
                        "sha-256:v1",
                        digest(canonicalBytes(redacted.trace()))));

        int accepted = 0;
        int duplicate = 0;
        int rejected = spanResults.size();
        int writeIndex = 0;
        for (int spanIndex = 0; spanIndex < trace.path("spans").size(); spanIndex++) {
            JsonNode span = trace.path("spans").path(spanIndex);
            int currentSpanIndex = spanIndex;
            boolean alreadyRejected = spanResults.stream()
                    .anyMatch(result -> result.index() == currentSpanIndex);
            if (alreadyRejected) {
                continue;
            }
            TraceWritePort.SpanWriteResult outcome = writeResult.spans().get(writeIndex++);
            if (outcome.outcome() == Outcome.ACCEPTED) {
                accepted++;
                spanResults.add(new SpanResult(
                        spanIndex, span.path("spanId").asText(), "ACCEPTED", List.of()));
            }
            else if (outcome.outcome() == Outcome.DUPLICATE) {
                duplicate++;
                spanResults.add(new SpanResult(
                        spanIndex, span.path("spanId").asText(), "DUPLICATE", List.of()));
            }
            else {
                rejected++;
                spanResults.add(new SpanResult(
                        spanIndex,
                        span.path("spanId").asText(),
                        "REJECTED",
                        List.of(new ItemError(
                                outcome.code() == null ? "SPAN_CONFLICT" : outcome.code(),
                                "The immutable span conflicts with its first accepted value",
                                "/traces/" + traceIndex + "/spans/" + spanIndex))));
            }
        }
        spanResults.sort(java.util.Comparator.comparingInt(SpanResult::index));
        if (accepted > 0) {
            events.traceAccepted(new IngestionEventPort.TraceAccepted(
                    projectId, trace.path("traceId").asText(), accepted, duplicate));
        }
        String status = rejected > 0 ? (accepted + duplicate > 0 ? "PARTIAL" : "REJECTED")
                : (accepted > 0 ? "ACCEPTED" : "DUPLICATE");
        return new TraceResult(
                traceIndex,
                trace.path("traceId").asText(),
                status,
                accepted,
                duplicate,
                rejected,
                spanResults,
                List.of());
    }

    private static TraceResult rejectedTrace(
            int traceIndex,
            JsonNode trace,
            List<TraceContractValidator.Violation> failures) {
        List<SpanResult> spans = new ArrayList<>();
        for (int spanIndex = 0; spanIndex < trace.path("spans").size(); spanIndex++) {
            JsonNode span = trace.path("spans").path(spanIndex);
            spans.add(new SpanResult(
                    spanIndex,
                    validSpanId(span.path("spanId").asText())
                            ? span.path("spanId").asText() : null,
                    "REJECTED",
                    List.of()));
        }
        return new TraceResult(
                traceIndex,
                validTraceId(trace.path("traceId").asText())
                        ? trace.path("traceId").asText() : null,
                "REJECTED",
                0,
                0,
                Math.max(1, spans.size()),
                spans,
                failures.stream().map(TraceIngestionController::itemError).limit(32).toList());
    }

    private static IngestionSummary summary(List<TraceResult> traces) {
        int acceptedTraces = 0;
        int duplicateTraces = 0;
        int rejectedTraces = 0;
        int acceptedSpans = 0;
        int duplicateSpans = 0;
        int rejectedSpans = 0;
        for (TraceResult trace : traces) {
            if (trace.status().equals("ACCEPTED")) {
                acceptedTraces++;
            }
            else if (trace.status().equals("DUPLICATE")) {
                duplicateTraces++;
            }
            else {
                rejectedTraces++;
            }
            acceptedSpans += trace.acceptedSpans();
            duplicateSpans += trace.duplicateSpans();
            rejectedSpans += trace.rejectedSpans();
        }
        return new IngestionSummary(
                acceptedTraces, duplicateTraces, rejectedTraces,
                acceptedSpans, duplicateSpans, rejectedSpans);
    }

    private byte[] canonicalBytes(JsonNode value) {
        try {
            return json.writeValueAsBytes(canonicalize(value, ""));
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException("CANNOT_CANONICALIZE_TRACE", exception);
        }
    }

    private JsonNode canonicalize(JsonNode value, String path) {
        if (value.isObject()) {
            ObjectNode sorted = json.createObjectNode();
            List<Map.Entry<String, JsonNode>> fields = new ArrayList<>();
            Iterator<Map.Entry<String, JsonNode>> iterator = value.properties().iterator();
            iterator.forEachRemaining(fields::add);
            fields.sort(Map.Entry.comparingByKey());
            fields.forEach(entry -> sorted.set(
                    entry.getKey(), canonicalize(
                            entry.getValue(), path + "/" + pointer(entry.getKey()))));
            return sorted;
        }
        if (value.isArray()) {
            ArrayNode canonical = json.createArrayNode();
            for (int index = 0; index < value.size(); index++) {
                canonical.add(canonicalize(value.path(index), path + "/" + index));
            }
            return canonical;
        }
        if (value.isTextual() && timestampPath(path)) {
            try {
                return TextNode.valueOf(OffsetDateTime.parse(value.asText())
                        .toInstant().toString());
            }
            catch (DateTimeParseException exception) {
                return value.deepCopy();
            }
        }
        return value.deepCopy();
    }

    private static boolean timestampPath(String path) {
        return path.equals("/sentAt")
                || path.matches("/traces/\\d+/(?:startedAt|endedAt)")
                || path.matches("/traces/\\d+/spans/\\d+/(?:startedAt|endedAt)")
                || path.matches("/traces/\\d+/spans/\\d+/events/\\d+/timestamp");
    }

    private static String pointer(String segment) {
        return segment.replace("~", "~0").replace("/", "~1");
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        }
        catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static boolean validTraceId(String value) {
        return value.matches("^(?!0{32}$)[0-9a-f]{32}$");
    }

    private static boolean validSpanId(String value) {
        return value.matches("^(?!0{16}$)[0-9a-f]{16}$");
    }

    private static MediaType mediaType(String value) {
        try {
            return value == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(value);
        }
        catch (IllegalArgumentException exception) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    private static ItemError itemError(TraceContractValidator.Violation violation) {
        return new ItemError(violation.code(), violation.message(), violation.path());
    }

    private ResponseEntity<?> replay(IdempotencyPort.StoredResponse response) {
        return ResponseEntity.status(response.status())
                .header(REQUEST_ID_HEADER, response.requestId())
                .contentType(MediaType.parseMediaType(response.contentType()))
                .body(new String(response.body(), StandardCharsets.UTF_8));
    }

    private ResponseEntity<?> problem(
            int status,
            String type,
            String title,
            String code,
            String message,
            String requestId,
            List<ItemError> errors,
            long retryAfterSeconds) {
        recordMetric(status, code);
        return ResponseEntity.status(status)
                .header(REQUEST_ID_HEADER, requestId)
                .header("Retry-After", Long.toString(retryAfterSeconds))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(new ErrorResponse(
                        "https://springagentops.io/problems/" + type,
                        title, status, code, message, requestId, errors));
    }

    private ResponseEntity<?> problem(
            int status,
            String type,
            String title,
            String code,
            String message,
            String requestId,
            List<ItemError> errors) {
        recordMetric(status, code);
        return ResponseEntity.status(status)
                .header(REQUEST_ID_HEADER, requestId)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(new ErrorResponse(
                        "https://springagentops.io/problems/" + type,
                        title, status, code, message, requestId, errors));
    }

    private void recordMetric(int status, String code) {
        meters.counter(
                "springagentops.ingestion.requests",
                "status", Integer.toString(status),
                "code", code).increment();
    }

    private record ErrorResponse(
            String type,
            String title,
            int status,
            String code,
            String message,
            String requestId,
            List<ItemError> errors) {
    }

    private record ItemError(String code, String message, String path) {
    }

    private record IngestionSummary(
            int acceptedTraces,
            int duplicateTraces,
            int rejectedTraces,
            int acceptedSpans,
            int duplicateSpans,
            int rejectedSpans) {
    }

    private record SpanResult(
            int index,
            @JsonInclude(JsonInclude.Include.NON_NULL) String spanId,
            String status,
            List<ItemError> errors) {
    }

    private record TraceResult(
            int index,
            @JsonInclude(JsonInclude.Include.NON_NULL) String traceId,
            String status,
            int acceptedSpans,
            int duplicateSpans,
            int rejectedSpans,
            List<SpanResult> spans,
            List<ItemError> errors) {
    }

    private record IngestionResponse(
            String requestId,
            String schemaVersion,
            IngestionSummary summary,
            List<TraceResult> traces) {
    }

    private static final class PolicyUnavailableException extends RuntimeException {
    }
}
