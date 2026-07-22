package io.springagentops.trace.query;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.trace.ContentStore;
import io.springagentops.trace.query.TraceQueryRepository.ContentDescriptor;
import io.springagentops.trace.query.TraceQueryRepository.ContentSlot;
import io.springagentops.trace.query.TraceQueryRepository.ContentState;
import io.springagentops.trace.query.TraceQueryRepository.Filter;
import io.springagentops.trace.query.internal.CursorCodec;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/traces")
public final class TraceQueryController {

    private static final Duration DEFAULT_WINDOW = Duration.ofHours(24);
    private static final Duration MAX_WINDOW = Duration.ofDays(30);
    private static final String REQUEST_ID_HEADER = "X-Request-Id";

    private final TraceQueryRepository repository;
    private final ContentStore contentStore;
    private final ProjectAccessAuthorizer authorizer;
    private final CursorCodec cursors;
    private final Clock clock;
    private final ObjectMapper json;

    @Autowired
    public TraceQueryController(
            TraceQueryRepository repository,
            ContentStore contentStore,
            ProjectAccessAuthorizer authorizer,
            CursorCodec cursors,
            Clock clock,
            ObjectMapper json) {
        this.repository = repository;
        this.contentStore = contentStore;
        this.authorizer = authorizer;
        this.cursors = cursors;
        this.clock = clock;
        this.json = json;
    }

    TraceQueryController(
            TraceQueryRepository repository,
            ContentStore contentStore,
            ProjectAccessAuthorizer authorizer,
            CursorCodec cursors,
            Clock clock) {
        this(repository, contentStore, authorizer, cursors, clock, new ObjectMapper());
    }

    @GetMapping
    public ResponseEntity<?> list(
            @PathVariable String projectId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String environment,
            @RequestParam(required = false) String serviceName,
            @RequestParam(required = false) String agent,
            @RequestParam(required = false) String model,
            @RequestParam(required = false) String tool,
            @RequestParam(required = false) Long minDurationMs,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit,
            Principal principal) {
        String requestId = requestId();
        if (!authorized(principal, projectId)) {
            return notFound(requestId, false);
        }
        try {
            Instant end = to == null ? clock.instant() : Instant.parse(to);
            Instant start = from == null ? end.minus(DEFAULT_WINDOW) : Instant.parse(from);
            validateWindow(start, end);
            if (limit < 1 || limit > 200) {
                throw new InvalidQueryException("limit", "must be between 1 and 200");
            }
            if (minDurationMs != null && minDurationMs < 0) {
                throw new InvalidQueryException("minDurationMs", "must not be negative");
            }
            validateTraceId(traceId, "traceId", true);
            Filter filter = new Filter(
                    start, end,
                    bounded(status, "status"),
                    bounded(environment, "environment"),
                    bounded(serviceName, "serviceName"),
                    bounded(agent, "agent"),
                    bounded(model, "model"),
                    bounded(tool, "tool"),
                    minDurationMs,
                    traceId);
            TraceQueryRepository.CursorPosition position = cursor == null
                    ? null : cursors.decode(cursor, projectId, filter);
            TraceQueryRepository.Page page = repository.list(projectId, filter, position, limit);
            String next = page.next() == null ? null : cursors.encode(projectId, filter, page.next());
            return ResponseEntity.ok()
                    .header(REQUEST_ID_HEADER, requestId)
                    .cacheControl(CacheControl.noStore())
                    .body(new ListResponse(page.items(), next, new QueryWindow(start, end)));
        }
        catch (CursorCodec.InvalidCursorException exception) {
            return problem(400, "INVALID_CURSOR", "The cursor is invalid for this query",
                    requestId, List.of(new FieldError("cursor", "invalid or bound to another query")), false);
        }
        catch (InvalidQueryException | java.time.format.DateTimeParseException exception) {
            String field = exception instanceof InvalidQueryException invalid ? invalid.field() : "from/to";
            return problem(400, "INVALID_QUERY", "The query parameters are invalid",
                    requestId, List.of(new FieldError(field, exception.getMessage())), false);
        }
        catch (RuntimeException exception) {
            return problem(503, "QUERY_UNAVAILABLE", "Trace query is temporarily unavailable",
                    requestId, List.of(), false);
        }
    }

    @GetMapping("/{traceId}")
    public ResponseEntity<?> detail(
            @PathVariable String projectId,
            @PathVariable String traceId,
            Principal principal) {
        String requestId = requestId();
        if (!authorized(principal, projectId)) {
            return notFound(requestId, false);
        }
        try {
            validateTraceId(traceId, "traceId", false);
            return repository.findDetail(projectId, traceId)
                    .<ResponseEntity<?>>map(detail -> ResponseEntity.ok()
                            .header(REQUEST_ID_HEADER, requestId)
                            .cacheControl(CacheControl.noStore())
                            .body(detail))
                    .orElseGet(() -> notFound(requestId, false));
        }
        catch (InvalidQueryException exception) {
            return problem(400, "INVALID_QUERY", "The path identifier is invalid",
                    requestId, List.of(new FieldError(exception.field(), exception.getMessage())), false);
        }
        catch (RuntimeException exception) {
            return problem(503, "QUERY_UNAVAILABLE", "Trace query is temporarily unavailable",
                    requestId, List.of(), false);
        }
    }

    @GetMapping("/{traceId}/spans/{spanId}/contents/{slot}")
    public ResponseEntity<?> content(
            @PathVariable String projectId,
            @PathVariable String traceId,
            @PathVariable String spanId,
            @PathVariable String slot,
            Principal principal) {
        String requestId = requestId();
        if (!authorized(principal, projectId)) {
            return notFound(requestId, true);
        }
        try {
            validateTraceId(traceId, "traceId", false);
            validateSpanId(spanId);
            ContentSlot contentSlot = parseSlot(slot);
            ContentDescriptor descriptor = repository.findContent(
                    projectId, traceId, spanId, contentSlot).orElse(null);
            if (descriptor == null) {
                return notFound(requestId, true);
            }
            if (descriptor.state() == ContentState.PENDING) {
                return problem(503, "CONTENT_UNAVAILABLE", "Captured content is temporarily unavailable",
                        requestId, List.of(), true);
            }
            if (descriptor.state() != ContentState.AVAILABLE) {
                return contentResponse(requestId,
                        new ContentResponse(descriptor.state(), descriptor.mediaType(), null));
            }
            ContentStore.ContentObject object = contentStore.read(
                            new ContentStore.ContentReference(descriptor.opaqueReference()))
                    .orElse(null);
            if (object == null) {
                return problem(503, "CONTENT_UNAVAILABLE", "Captured content is temporarily unavailable",
                        requestId, List.of(), true);
            }
            JsonNode value = parseContent(object.bytes());
            ContentState state = isEmpty(value) ? ContentState.CAPTURED_EMPTY : ContentState.AVAILABLE;
            return contentResponse(requestId, new ContentResponse(state, object.mediaType(), value));
        }
        catch (InvalidQueryException exception) {
            return problem(400, "INVALID_QUERY", "The path identifier is invalid",
                    requestId, List.of(new FieldError(exception.field(), exception.getMessage())), true);
        }
        catch (RuntimeException exception) {
            return problem(503, "CONTENT_UNAVAILABLE", "Captured content is temporarily unavailable",
                    requestId, List.of(), true);
        }
    }

    private ResponseEntity<?> contentResponse(String requestId, ContentResponse body) {
        return ResponseEntity.ok()
                .header(REQUEST_ID_HEADER, requestId)
                .header(HttpHeaders.CACHE_CONTROL, "no-store, private")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(body);
    }

    private ResponseEntity<?> notFound(String requestId, boolean content) {
        return problem(404, "RESOURCE_NOT_FOUND", "The requested resource was not found",
                requestId, List.of(), content);
    }

    private ResponseEntity<?> problem(
            int status,
            String code,
            String message,
            String requestId,
            List<FieldError> fields,
            boolean content) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header(REQUEST_ID_HEADER, requestId);
        if (content) {
            response.header(HttpHeaders.CACHE_CONTROL, "no-store, private")
                    .header(HttpHeaders.PRAGMA, "no-cache");
        }
        return response.body(new Problem(
                "about:blank", status == 404 ? "Not Found" : "Query Error",
                status, code, message, requestId, fields));
    }

    private boolean authorized(Principal principal, String projectId) {
        try {
            return principal != null && authorizer.canRead(principal, projectId);
        }
        catch (RuntimeException exception) {
            return false;
        }
    }

    private JsonNode parseContent(byte[] bytes) {
        try {
            return json.readTree(new String(bytes, StandardCharsets.UTF_8));
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException("stored content is invalid", exception);
        }
    }

    private static boolean isEmpty(JsonNode value) {
        return value == null || value.isNull()
                || (value.isTextual() && value.asText().isEmpty())
                || (value.isArray() && value.isEmpty())
                || (value.isObject() && value.isEmpty());
    }

    private static void validateWindow(Instant from, Instant to) {
        if (!from.isBefore(to)) {
            throw new InvalidQueryException("from", "must be before to");
        }
        if (Duration.between(from, to).compareTo(MAX_WINDOW) > 0) {
            throw new InvalidQueryException("from/to", "window must not exceed 30 days");
        }
    }

    private static String bounded(String value, String field) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isEmpty() || normalized.length() > 255) {
            throw new InvalidQueryException(field, "must contain 1 to 255 characters");
        }
        return normalized;
    }

    private static void validateTraceId(String value, String field, boolean optional) {
        if (value == null && optional) {
            return;
        }
        if (value == null || !value.matches("[0-9a-f]{32}")) {
            throw new InvalidQueryException(field, "must contain 32 lowercase hex characters");
        }
    }

    private static void validateSpanId(String value) {
        if (value == null || !value.matches("[0-9a-f]{16}")) {
            throw new InvalidQueryException("spanId", "must contain 16 lowercase hex characters");
        }
    }

    private static ContentSlot parseSlot(String value) {
        return switch (value) {
            case "input" -> ContentSlot.INPUT;
            case "output" -> ContentSlot.OUTPUT;
            case "stackTrace" -> ContentSlot.STACK_TRACE;
            default -> throw new InvalidQueryException(
                    "slot", "must be input, output, or stackTrace");
        };
    }

    private static String requestId() {
        return UUID.randomUUID().toString();
    }

    private record ListResponse(
            List<TraceQueryRepository.TraceListItem> items,
            String nextCursor,
            QueryWindow queryWindow) {
    }

    private record QueryWindow(Instant from, Instant to) {
    }

    private record ContentResponse(ContentState state, String mediaType, JsonNode value) {
    }

    private record FieldError(String field, String message) {
    }

    private record Problem(
            String type,
            String title,
            int status,
            String code,
            String message,
            String requestId,
            List<FieldError> fields) {
    }

    private static final class InvalidQueryException extends IllegalArgumentException {
        private final String field;

        private InvalidQueryException(String field, String message) {
            super(message);
            this.field = field;
        }

        private String field() {
            return field;
        }
    }
}
