package io.springagentops.trace.query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;

/** Project-scoped read projections for the Trace Query API. */
public interface TraceQueryRepository {

    Page list(String projectId, Filter filter, CursorPosition cursor, int limit);

    Optional<TraceDetail> findDetail(String projectId, String traceId);

    Optional<ContentDescriptor> findContent(
            String projectId, String traceId, String spanId, ContentSlot slot);

    record Filter(
            Instant from,
            Instant to,
            String status,
            String environment,
            String serviceName,
            String agent,
            String model,
            String tool,
            Long minDurationMs,
            String traceId) {
    }

    record CursorPosition(Instant startedAt, String traceId) {
    }

    record Page(List<TraceListItem> items, CursorPosition next) {
        public Page {
            items = List.copyOf(items);
        }
    }

    record TraceListItem(
            String traceId,
            Instant startedAt,
            String serviceName,
            String environment,
            String agent,
            String status,
            long durationMs,
            long tokenCount,
            BigDecimal estimatedCost,
            String estimatedCostStatus) {
    }

    record TraceDetail(TraceListItem trace, String rootSpanId, String completion, List<SpanDetail> spans) {
        public TraceDetail {
            spans = List.copyOf(spans);
        }
    }

    record SpanDetail(
            String spanId,
            String parentSpanId,
            String relation,
            String type,
            String kind,
            String name,
            Instant startedAt,
            Instant endedAt,
            JsonNode status,
            JsonNode attributes,
            JsonNode events,
            JsonNode links,
            Map<String, ContentState> contentAvailability) {
        public SpanDetail {
            contentAvailability = Map.copyOf(contentAvailability);
        }
    }

    record ContentDescriptor(
            ContentState state,
            String mediaType,
            String opaqueReference) {
    }

    enum ContentSlot {
        INPUT("input", "INPUT"),
        OUTPUT("output", "OUTPUT"),
        STACK_TRACE("stackTrace", "ERROR_STACK");

        private final String jsonField;
        private final String storageKind;

        ContentSlot(String jsonField, String storageKind) {
            this.jsonField = jsonField;
            this.storageKind = storageKind;
        }

        public String jsonField() {
            return jsonField;
        }

        public String storageKind() {
            return storageKind;
        }
    }

    enum ContentState {
        NOT_CAPTURED,
        CAPTURED_EMPTY,
        AVAILABLE,
        EXPIRED,
        DELETED,
        PENDING
    }
}
