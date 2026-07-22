package io.springagentops.trace.query.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.trace.query.TraceQueryRepository;
import org.springframework.jdbc.core.JdbcTemplate;

/** MySQL read projection adapter. List queries never select Span JSON or Content. */
public final class JdbcTraceQueryRepository implements TraceQueryRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcTraceQueryRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Page list(String projectId, Filter filter, CursorPosition cursor, int limit) {
        requireProject(projectId);
        if (limit < 1 || limit > 200) {
            throw new IllegalArgumentException("limit must be between 1 and 200");
        }
        StringBuilder sql = new StringBuilder("SELECT trace.external_trace_id, trace.started_at, "
                + "trace.service_name, trace.environment_name, trace.agent_name, trace.status_code, "
                + "trace.duration_ms, trace.token_count, trace.estimated_cost, trace.estimated_cost_status "
                + "FROM trace_record trace WHERE trace.project_id = ? "
                + "AND trace.started_at >= ? AND trace.started_at < ?");
        List<Object> arguments = new ArrayList<>();
        arguments.add(projectId);
        arguments.add(local(filter.from()));
        arguments.add(local(filter.to()));
        equal(sql, arguments, "trace.status_code", filter.status());
        equal(sql, arguments, "trace.environment_name", filter.environment());
        equal(sql, arguments, "trace.service_name", filter.serviceName());
        equal(sql, arguments, "trace.agent_name", filter.agent());
        if (filter.minDurationMs() != null) {
            sql.append(" AND trace.duration_ms >= ?");
            arguments.add(filter.minDurationMs());
        }
        if (filter.traceId() != null) {
            sql.append(" AND trace.external_trace_id = ?");
            arguments.add(hex(filter.traceId(), 16));
        }
        existsSpan(sql, arguments, projectId, "model_name", filter.model());
        existsSpan(sql, arguments, projectId, "tool_name", filter.tool());
        if (cursor != null) {
            sql.append(" AND (trace.started_at < ? OR (trace.started_at = ? "
                    + "AND trace.external_trace_id < ?))");
            LocalDateTime cursorTime = local(cursor.startedAt());
            arguments.add(cursorTime);
            arguments.add(cursorTime);
            arguments.add(hex(cursor.traceId(), 16));
        }
        sql.append(" ORDER BY trace.started_at DESC, trace.external_trace_id DESC LIMIT ?");
        arguments.add(limit + 1);

        List<TraceListItem> rows = jdbc.query(sql.toString(), (result, row) -> new TraceListItem(
                HexFormat.of().formatHex(result.getBytes("external_trace_id")),
                instant(result.getObject("started_at", LocalDateTime.class)),
                result.getString("service_name"),
                result.getString("environment_name"),
                result.getString("agent_name"),
                result.getString("status_code"),
                result.getLong("duration_ms"),
                result.getLong("token_count"),
                result.getObject("estimated_cost", BigDecimal.class),
                result.getString("estimated_cost_status")), arguments.toArray());
        boolean more = rows.size() > limit;
        List<TraceListItem> items = more ? List.copyOf(rows.subList(0, limit)) : List.copyOf(rows);
        CursorPosition next = more
                ? new CursorPosition(items.getLast().startedAt(), items.getLast().traceId())
                : null;
        return new Page(items, next);
    }

    @Override
    public Optional<TraceDetail> findDetail(String projectId, String traceId) {
        requireProject(projectId);
        byte[] traceIdBytes = hex(traceId, 16);
        List<TraceRow> traces = jdbc.query("SELECT external_trace_id, root_span_id, completion, started_at, "
                        + "service_name, environment_name, agent_name, status_code, duration_ms, token_count, "
                        + "estimated_cost, estimated_cost_status FROM trace_record "
                        + "WHERE project_id = ? AND external_trace_id = ?",
                (result, row) -> new TraceRow(
                        new TraceListItem(
                                HexFormat.of().formatHex(result.getBytes("external_trace_id")),
                                instant(result.getObject("started_at", LocalDateTime.class)),
                                result.getString("service_name"),
                                result.getString("environment_name"),
                                result.getString("agent_name"),
                                result.getString("status_code"),
                                result.getLong("duration_ms"),
                                result.getLong("token_count"),
                                result.getObject("estimated_cost", BigDecimal.class),
                                result.getString("estimated_cost_status")),
                        nullableHex(result.getBytes("root_span_id")),
                        result.getString("completion")),
                projectId, traceIdBytes);
        if (traces.isEmpty()) {
            return Optional.empty();
        }
        List<RawSpan> rawSpans = jdbc.query("SELECT external_span_id, parent_span_id, span_type, started_at, "
                        + "ended_at, span_json FROM span_record WHERE project_id = ? AND external_trace_id = ? "
                        + "ORDER BY started_at, external_span_id",
                (result, row) -> {
                    JsonNode span = parse(result.getString("span_json"));
                    return new RawSpan(
                            HexFormat.of().formatHex(result.getBytes("external_span_id")),
                            nullableHex(result.getBytes("parent_span_id")),
                            result.getString("span_type"),
                            instant(result.getObject("started_at", LocalDateTime.class)),
                            nullableInstant(result.getObject("ended_at", LocalDateTime.class)),
                            span);
                }, projectId, traceIdBytes);
        Map<String, RawSpan> byId = new HashMap<>();
        rawSpans.forEach(span -> byId.put(span.spanId(), span));
        Map<String, Map<String, ContentState>> content = contentStates(projectId, traceIdBytes);
        List<SpanDetail> spans = rawSpans.stream()
                .sorted(Comparator.comparing(RawSpan::startedAt).thenComparing(RawSpan::spanId))
                .map(span -> detail(span, byId, content.getOrDefault(span.spanId(), Map.of())))
                .toList();
        TraceRow trace = traces.getFirst();
        return Optional.of(new TraceDetail(trace.item(), trace.rootSpanId(), trace.completion(), spans));
    }

    @Override
    public Optional<ContentDescriptor> findContent(
            String projectId,
            String traceId,
            String spanId,
            ContentSlot slot) {
        requireProject(projectId);
        byte[] traceIdBytes = hex(traceId, 16);
        byte[] spanIdBytes = hex(spanId, 8);
        List<String> spans = jdbc.query(
                "SELECT span_json FROM span_record WHERE project_id = ? "
                        + "AND external_trace_id = ? AND external_span_id = ?",
                (result, row) -> result.getString(1),
                projectId, traceIdBytes, spanIdBytes);
        if (spans.isEmpty()) {
            return Optional.empty();
        }
        JsonNode span = parse(spans.getFirst());
        JsonNode content = slot == ContentSlot.STACK_TRACE
                ? span.path("error").path(slot.jsonField())
                : span.path(slot.jsonField());
        if (content.isMissingNode() || content.isNull()
                || "NOT_CAPTURED".equals(content.path("state").asText())) {
            return Optional.of(new ContentDescriptor(ContentState.NOT_CAPTURED, null, null));
        }
        List<ContentRow> rows = jdbc.query(
                "SELECT status, media_type, opaque_reference FROM content_reference "
                        + "WHERE project_id = ? AND external_trace_id = ? AND external_span_id = ? "
                        + "AND content_kind = ?",
                (result, row) -> new ContentRow(
                        result.getString("status"),
                        result.getString("media_type"),
                        result.getString("opaque_reference")),
                projectId, traceIdBytes, spanIdBytes, slot.storageKind());
        if (rows.isEmpty()) {
            return Optional.of(new ContentDescriptor(
                    ContentState.EXPIRED, content.path("mediaType").asText(null), null));
        }
        ContentRow row = rows.getFirst();
        ContentState state = storageState(row.status());
        String reference = state == ContentState.AVAILABLE || state == ContentState.PENDING
                ? row.reference() : null;
        return Optional.of(new ContentDescriptor(state, row.mediaType(), reference));
    }

    private static void existsSpan(
            StringBuilder sql,
            List<Object> arguments,
            String projectId,
            String column,
            String value) {
        if (value == null) {
            return;
        }
        sql.append(" AND EXISTS (SELECT 1 FROM span_record span WHERE span.project_id = ? "
                + "AND span.trace_internal_id = trace.internal_id AND span.")
                .append(column).append(" = ?)");
        arguments.add(projectId);
        arguments.add(value);
    }

    private static void equal(
            StringBuilder sql,
            List<Object> arguments,
            String column,
            String value) {
        if (value != null) {
            sql.append(" AND ").append(column).append(" = ?");
            arguments.add(value);
        }
    }

    private static LocalDateTime local(Instant value) {
        if (value == null) {
            throw new IllegalArgumentException("query time range is required");
        }
        return LocalDateTime.ofInstant(value, ZoneOffset.UTC);
    }

    private static Instant instant(LocalDateTime value) {
        return value.toInstant(ZoneOffset.UTC);
    }

    private static byte[] hex(String value, int bytes) {
        if (value == null || value.length() != bytes * 2) {
            throw new IllegalArgumentException("invalid hexadecimal identifier");
        }
        try {
            return HexFormat.of().parseHex(value);
        }
        catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("invalid hexadecimal identifier", exception);
        }
    }

    private static void requireProject(String projectId) {
        if (projectId == null || projectId.isBlank() || projectId.length() > 128) {
            throw new IllegalArgumentException("valid projectId is required");
        }
    }

    private SpanDetail detail(
            RawSpan span,
            Map<String, RawSpan> byId,
            Map<String, ContentState> storedContent) {
        JsonNode value = span.json();
        Map<String, ContentState> availability = new HashMap<>();
        availability.put("input", contentState(value.path("input"), "INPUT", storedContent));
        availability.put("output", contentState(value.path("output"), "OUTPUT", storedContent));
        availability.put("stackTrace", contentState(
                value.path("error").path("stackTrace"), "ERROR_STACK", storedContent));
        return new SpanDetail(
                span.spanId(),
                span.parentSpanId(),
                relation(span, byId),
                span.type(),
                value.path("kind").asText(null),
                value.path("name").asText(null),
                span.startedAt(),
                span.endedAt(),
                copy(value.path("status")),
                copy(value.path("attributes")),
                copy(value.path("events")),
                copy(value.path("links")),
                availability);
    }

    private Map<String, Map<String, ContentState>> contentStates(String projectId, byte[] traceId) {
        Map<String, Map<String, ContentState>> values = new HashMap<>();
        jdbc.query("SELECT external_span_id, content_kind, status FROM content_reference "
                        + "WHERE project_id = ? AND external_trace_id = ?",
                result -> {
                    String spanId = HexFormat.of().formatHex(result.getBytes("external_span_id"));
                    values.computeIfAbsent(spanId, ignored -> new HashMap<>()).put(
                            result.getString("content_kind"),
                            publicAvailability(result.getString("status")));
                }, projectId, traceId);
        return values;
    }

    private static ContentState publicAvailability(String storageStatus) {
        ContentState state = storageState(storageStatus);
        return state == ContentState.PENDING ? ContentState.EXPIRED : state;
    }

    private static ContentState contentState(
            JsonNode node,
            String kind,
            Map<String, ContentState> storedContent) {
        if (node.isMissingNode() || node.isNull()
                || "NOT_CAPTURED".equals(node.path("state").asText())) {
            return ContentState.NOT_CAPTURED;
        }
        return storedContent.getOrDefault(kind, ContentState.EXPIRED);
    }

    private static ContentState storageState(String value) {
        return switch (value) {
            case "AVAILABLE" -> ContentState.AVAILABLE;
            case "STAGED" -> ContentState.PENDING;
            case "DELETE_PENDING" -> ContentState.EXPIRED;
            case "DELETED" -> ContentState.DELETED;
            default -> ContentState.EXPIRED;
        };
    }

    private static String relation(RawSpan span, Map<String, RawSpan> byId) {
        if (span.parentSpanId() == null) {
            return "ROOT";
        }
        Set<String> visited = new HashSet<>();
        visited.add(span.spanId());
        String cursor = span.parentSpanId();
        while (cursor != null) {
            if (!visited.add(cursor)) {
                return "ORPHAN";
            }
            RawSpan parent = byId.get(cursor);
            if (parent == null) {
                return "ORPHAN";
            }
            cursor = parent.parentSpanId();
        }
        return "CHILD";
    }

    private JsonNode parse(String value) {
        try {
            return json.readTree(value);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored span JSON is invalid", exception);
        }
    }

    private JsonNode copy(JsonNode value) {
        return value.isMissingNode() ? json.nullNode() : value.deepCopy();
    }

    private static String nullableHex(byte[] value) {
        return value == null ? null : HexFormat.of().formatHex(value);
    }

    private static Instant nullableInstant(LocalDateTime value) {
        return value == null ? null : instant(value);
    }

    private record TraceRow(TraceListItem item, String rootSpanId, String completion) {
    }

    private record RawSpan(
            String spanId,
            String parentSpanId,
            String type,
            Instant startedAt,
            Instant endedAt,
            JsonNode json) {
    }

    private record ContentRow(String status, String mediaType, String reference) {
    }
}
