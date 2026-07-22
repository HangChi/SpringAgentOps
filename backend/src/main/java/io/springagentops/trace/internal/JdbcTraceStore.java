package io.springagentops.trace.internal;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.springagentops.ingestion.TraceWritePort;
import io.springagentops.trace.ContentStore;
import io.springagentops.trace.TraceStore;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** MySQL adapter; all uniqueness and concurrency decisions are made by InnoDB. */
public final class JdbcTraceStore implements TraceStore, TraceWritePort {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final ContentStore contentStore;
    private final Clock clock;

    public JdbcTraceStore(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ObjectMapper json,
            ContentStore contentStore,
            Clock clock) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.json = json;
        this.contentStore = contentStore;
        this.clock = clock;
    }

    @Override
    public TraceWriteResult write(TraceWriteCommand command) {
        WriteResult stored = write(command.projectId(), new NormalizedTraceWrite(
                command.source(), command.resource(), command.redactedTrace(),
                command.digestAlgorithm(), command.traceDigest()));
        return new TraceWriteResult(stored.spans().stream()
                .map(span -> new SpanWriteResult(
                        span.spanId(),
                        TraceWritePort.Outcome.valueOf(span.outcome().name()),
                        span.outcome() == TraceStore.Outcome.SPAN_CONFLICT
                                ? "SPAN_CONFLICT" : null))
                .toList());
    }

    @Override
    public WriteResult write(String projectId, NormalizedTraceWrite write) {
        requireProject(projectId);
        List<PreparedSpan> prepared = prepare(projectId, write);
        List<PreparedContent> allContent = prepared.stream()
                .flatMap(span -> span.content().stream())
                .toList();
        List<PreparedContent> acceptedContent = new ArrayList<>();
        List<SpanResult> results;
        try {
            results = transactions.execute(status -> persist(
                    projectId, write, prepared, acceptedContent));
        }
        catch (RuntimeException exception) {
            allContent.forEach(this::discardQuietly);
            throw exception;
        }
        if (results == null) {
            allContent.forEach(this::discardQuietly);
            throw new IllegalStateException("trace transaction returned no result");
        }

        allContent.stream()
                .filter(content -> !acceptedContent.contains(content))
                .forEach(this::discardQuietly);
        acceptedContent.forEach(content -> finalizeContent(projectId, content));
        return new WriteResult(results);
    }

    @Override
    public Optional<String> findDigest(String projectId, String traceId, String spanId) {
        requireProject(projectId);
        List<byte[]> values = jdbc.query(
                "SELECT canonical_digest FROM span_record "
                        + "WHERE project_id = ? AND external_trace_id = ? AND external_span_id = ?",
                (result, row) -> result.getBytes(1),
                projectId,
                TraceStorageCodec.hex(traceId, 16, "traceId"),
                TraceStorageCodec.hex(spanId, 8, "spanId"));
        return values.stream().findFirst().map(TraceStorageCodec::hex);
    }

    private List<PreparedSpan> prepare(String projectId, NormalizedTraceWrite write) {
        List<PreparedSpan> prepared = new ArrayList<>();
        List<PreparedContent> staged = new ArrayList<>();
        try {
            for (JsonNode rawSpan : write.redactedTrace().path("spans")) {
                byte[] digest = TraceStorageCodec.canonicalDigest(json, rawSpan);
                ObjectNode storedSpan = rawSpan.deepCopy();
                List<PreparedContent> contents = new ArrayList<>();
                int before = contents.size();
                capture(projectId, storedSpan, "input", "INPUT", contents);
                staged.addAll(contents.subList(before, contents.size()));
                before = contents.size();
                capture(projectId, storedSpan, "output", "OUTPUT", contents);
                staged.addAll(contents.subList(before, contents.size()));
                JsonNode error = storedSpan.path("error");
                if (error.isObject()) {
                    before = contents.size();
                    capture(projectId, (ObjectNode) error, "stackTrace", "ERROR_STACK", contents);
                    staged.addAll(contents.subList(before, contents.size()));
                }
                prepared.add(new PreparedSpan(rawSpan, storedSpan, digest, List.copyOf(contents)));
            }
            return List.copyOf(prepared);
        }
        catch (RuntimeException exception) {
            staged.forEach(this::discardQuietly);
            throw exception;
        }
    }

    private void capture(
            String projectId,
            ObjectNode owner,
            String field,
            String kind,
            List<PreparedContent> contents) {
        JsonNode content = owner.path(field);
        if (!content.isObject() || !"CAPTURED".equals(content.path("state").asText())
                || !content.has("value")) {
            return;
        }
        ObjectNode stored = content.deepCopy();
        JsonNode value = stored.remove("value");
        String mediaType = stored.path("mediaType").asText("application/json");
        ContentStore.StagedContent staged = contentStore.stage(projectId,
                new ContentStore.ContentPayload(
                        mediaType,
                        TraceStorageCodec.json(json, value).getBytes(StandardCharsets.UTF_8)));
        stored.put("contentReference", staged.reference().value());
        owner.set(field, stored);
        contents.add(new PreparedContent(kind, mediaType, staged));
    }

    private List<SpanResult> persist(
            String projectId,
            NormalizedTraceWrite write,
            List<PreparedSpan> spans,
            List<PreparedContent> acceptedContent) {
        JsonNode trace = write.redactedTrace();
        byte[] traceId = TraceStorageCodec.hex(trace.path("traceId").asText(), 16, "traceId");
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        upsertTrace(projectId, write, trace, traceId, now);
        byte[] traceInternalId = jdbc.queryForObject(
                "SELECT internal_id FROM trace_record WHERE project_id = ? AND external_trace_id = ?",
                byte[].class, projectId, traceId);

        List<SpanResult> results = new ArrayList<>();
        for (PreparedSpan span : spans) {
            String spanIdText = span.original().path("spanId").asText();
            byte[] spanId = TraceStorageCodec.hex(spanIdText, 8, "spanId");
            byte[] spanInternalId = TraceStorageCodec.uuid();
            boolean inserted;
            try {
                jdbc.update("INSERT INTO span_record (internal_id, trace_internal_id, project_id, "
                                + "external_trace_id, external_span_id, parent_span_id, canonical_digest, "
                                + "digest_algorithm, span_type, started_at, ended_at, span_json, "
                                + "agent_name, model_name, tool_name, input_tokens, output_tokens, "
                                + "reasoning_tokens, created_at) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        spanInternalId,
                        traceInternalId,
                        projectId,
                        traceId,
                        spanId,
                        optionalHex(span.original(), "parentSpanId", 8),
                        span.digest(),
                        write.digestAlgorithm(),
                        span.original().path("type").asText("UNKNOWN"),
                        TraceStorageCodec.timestamp(span.original(), "startedAt", true),
                        TraceStorageCodec.timestamp(span.original(), "endedAt", false),
                        TraceStorageCodec.json(json, span.stored()),
                        textAttribute(span.original(), "gen_ai.agent.name"),
                        firstTextAttribute(span.original(),
                                "gen_ai.request.model", "gen_ai.response.model"),
                        textAttribute(span.original(), "gen_ai.tool.name"),
                        longAttribute(span.original(), "gen_ai.usage.input_tokens"),
                        longAttribute(span.original(), "gen_ai.usage.output_tokens"),
                        longAttribute(span.original(), "gen_ai.usage.reasoning.output_tokens"),
                        now);
                inserted = true;
            }
            catch (DuplicateKeyException duplicate) {
                byte[] existing = jdbc.queryForObject(
                        "SELECT canonical_digest FROM span_record "
                                + "WHERE project_id = ? AND external_trace_id = ? AND external_span_id = ?",
                        byte[].class, projectId, traceId, spanId);
                results.add(new SpanResult(spanIdText,
                        Arrays.equals(existing, span.digest())
                                ? TraceStore.Outcome.DUPLICATE
                                : TraceStore.Outcome.SPAN_CONFLICT));
                inserted = false;
            }
            if (inserted) {
                for (PreparedContent content : span.content()) {
                    persistContent(projectId, traceId, spanId, content, now);
                    acceptedContent.add(content);
                }
                results.add(new SpanResult(spanIdText, TraceStore.Outcome.ACCEPTED));
            }
        }
        refreshTraceProjection(projectId, traceInternalId);
        return List.copyOf(results);
    }

    private void upsertTrace(
            String projectId,
            NormalizedTraceWrite write,
            JsonNode trace,
            byte[] traceId,
            LocalDateTime now) {
        ObjectNode metadata = trace.deepCopy();
        metadata.remove("spans");
        jdbc.update("INSERT INTO trace_record (internal_id, project_id, external_trace_id, root_span_id, "
                        + "completion, started_at, ended_at, source_json, resource_json, trace_metadata_json, "
                        + "service_name, environment_name, status_code, duration_ms, estimated_cost, "
                        + "estimated_cost_status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE "
                        + "started_at = LEAST(started_at, VALUES(started_at)), "
                        + "ended_at = CASE WHEN ended_at IS NULL THEN VALUES(ended_at) "
                        + "WHEN VALUES(ended_at) IS NULL THEN ended_at ELSE GREATEST(ended_at, VALUES(ended_at)) END, "
                        + "completion = CASE WHEN completion = 'COMPLETE' OR VALUES(completion) = 'COMPLETE' "
                        + "THEN 'COMPLETE' ELSE VALUES(completion) END, "
                        + "duration_ms = TIMESTAMPDIFF(MICROSECOND, started_at, ended_at) DIV 1000, "
                        + "status_code = COALESCE(VALUES(status_code), status_code), "
                        + "estimated_cost = COALESCE(VALUES(estimated_cost), estimated_cost), "
                        + "estimated_cost_status = COALESCE(VALUES(estimated_cost_status), estimated_cost_status), "
                        + "updated_at = VALUES(updated_at)",
                TraceStorageCodec.uuid(),
                projectId,
                traceId,
                optionalHex(trace, "rootSpanId", 8),
                trace.path("completion").asText("IN_PROGRESS"),
                TraceStorageCodec.timestamp(trace, "startedAt", true),
                TraceStorageCodec.timestamp(trace, "endedAt", false),
                TraceStorageCodec.json(json, write.source()),
                TraceStorageCodec.json(json, write.resource()),
                TraceStorageCodec.json(json, metadata),
                write.resource().path("serviceName").asText(null),
                write.resource().path("environment").asText(null),
                trace.path("status").path("code").asText(null),
                durationMillis(trace),
                decimal(trace.path("estimatedCost").path("amount")),
                trace.path("estimatedCost").path("status").asText(null),
                now,
                now);
    }

    private void refreshTraceProjection(String projectId, byte[] traceInternalId) {
        jdbc.update("UPDATE trace_record trace SET "
                        + "agent_name = (SELECT MAX(span.agent_name) FROM span_record span "
                        + "WHERE span.project_id = ? AND span.trace_internal_id = trace.internal_id), "
                        + "token_count = (SELECT COALESCE(SUM(span.input_tokens + span.output_tokens "
                        + "+ span.reasoning_tokens), 0) FROM span_record span "
                        + "WHERE span.project_id = ? AND span.trace_internal_id = trace.internal_id) "
                        + "WHERE trace.project_id = ? AND trace.internal_id = ?",
                projectId, projectId, projectId, traceInternalId);
    }

    private void persistContent(
            String projectId,
            byte[] traceId,
            byte[] spanId,
            PreparedContent content,
            LocalDateTime now) {
        jdbc.update("INSERT INTO content_reference (internal_id, project_id, external_trace_id, "
                        + "external_span_id, content_kind, media_type, opaque_reference, staging_token, "
                        + "status, staged_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'STAGED', ?)",
                TraceStorageCodec.uuid(), projectId, traceId, spanId, content.kind(), content.mediaType(),
                content.staged().reference().value(), content.staged().stagingToken(), now);
        jdbc.update("INSERT INTO storage_outbox (internal_id, project_id, event_type, aggregate_reference, "
                        + "payload_json, status, next_attempt_at, created_at) "
                        + "VALUES (?, ?, 'CONTENT_FINALIZE', ?, ?, 'PENDING', ?, ?)",
                TraceStorageCodec.uuid(),
                projectId,
                content.staged().reference().value(),
                "{\"reference\":\"" + content.staged().reference().value() + "\"}",
                now,
                now);
    }

    private void finalizeContent(String projectId, PreparedContent content) {
        try {
            contentStore.finalizeContent(content.staged());
            LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
            jdbc.update("UPDATE content_reference SET status = 'AVAILABLE', available_at = ? "
                            + "WHERE project_id = ? AND opaque_reference = ? AND status = 'STAGED'",
                    now, projectId, content.staged().reference().value());
            jdbc.update("UPDATE storage_outbox SET status = 'COMPLETED', completed_at = ? "
                            + "WHERE project_id = ? AND event_type = 'CONTENT_FINALIZE' AND aggregate_reference = ? "
                            + "AND status <> 'COMPLETED'",
                    now, projectId, content.staged().reference().value());
        }
        catch (RuntimeException retryable) {
            jdbc.update("UPDATE storage_outbox SET attempts = attempts + 1, "
                            + "next_attempt_at = ?, last_error_code = 'CONTENT_FINALIZE_FAILED' "
                            + "WHERE project_id = ? AND event_type = 'CONTENT_FINALIZE' AND aggregate_reference = ? "
                            + "AND status = 'PENDING'",
                    LocalDateTime.ofInstant(clock.instant().plusSeconds(30), ZoneOffset.UTC),
                    projectId,
                    content.staged().reference().value());
        }
    }

    private void discardQuietly(PreparedContent content) {
        try {
            contentStore.discard(content.staged());
        }
        catch (RuntimeException ignored) {
            // The reference was never committed and cannot be queried; store cleanup is best effort here.
        }
    }

    private static byte[] optionalHex(JsonNode node, String field, int length) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() || value.asText().isBlank()
                ? null
                : TraceStorageCodec.hex(value.asText(), length, field);
    }

    private static String textAttribute(JsonNode span, String name) {
        JsonNode value = span.path("attributes").path(name);
        return value.isTextual() ? value.asText() : null;
    }

    private static String firstTextAttribute(JsonNode span, String first, String second) {
        String value = textAttribute(span, first);
        return value == null ? textAttribute(span, second) : value;
    }

    private static long longAttribute(JsonNode span, String name) {
        JsonNode value = span.path("attributes").path(name);
        return value.canConvertToLong() ? value.asLong() : 0L;
    }

    private static long durationMillis(JsonNode trace) {
        LocalDateTime start = TraceStorageCodec.timestamp(trace, "startedAt", true);
        LocalDateTime end = TraceStorageCodec.timestamp(trace, "endedAt", false);
        return end == null ? 0L : Math.max(0L, Duration.between(start, end).toMillis());
    }

    private static BigDecimal decimal(JsonNode value) {
        return value.isNumber() ? value.decimalValue() : null;
    }

    private static void requireProject(String projectId) {
        if (projectId == null || projectId.isBlank() || projectId.length() > 128) {
            throw new IllegalArgumentException("valid projectId is required");
        }
    }

    private record PreparedSpan(
            JsonNode original,
            ObjectNode stored,
            byte[] digest,
            List<PreparedContent> content) {
    }

    private record PreparedContent(
            String kind,
            String mediaType,
            ContentStore.StagedContent staged) {
    }
}
