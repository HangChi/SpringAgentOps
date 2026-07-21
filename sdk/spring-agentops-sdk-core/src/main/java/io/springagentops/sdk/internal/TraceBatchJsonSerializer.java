package io.springagentops.sdk.internal;

import java.time.Instant;
import java.util.Objects;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class TraceBatchJsonSerializer {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String sourceName;
    private final String sourceVersion;

    public TraceBatchJsonSerializer(String sourceName, String sourceVersion) {
        this.sourceName = Objects.requireNonNull(sourceName, "sourceName");
        this.sourceVersion = Objects.requireNonNull(sourceVersion, "sourceVersion");
    }

    public byte[] serialize(
            Instant sentAt,
            ResourceIdentity resource,
            CompletedSpanRecord record) {
        Objects.requireNonNull(sentAt, "sentAt");
        Objects.requireNonNull(resource, "resource");
        Objects.requireNonNull(record, "record");

        ObjectNode batch = JSON.createObjectNode();
        batch.put("schemaVersion", "1.0.0");
        batch.put("sentAt", sentAt.toString());
        batch.set("source", source());
        batch.set("resource", resource(resource));
        batch.set("traces", traces(record));

        try {
            return JSON.writeValueAsBytes(batch);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Cannot serialize completed span record", exception);
        }
    }

    private ObjectNode source() {
        ObjectNode source = JSON.createObjectNode();
        source.put("name", sourceName);
        source.put("version", sourceVersion);
        return source;
    }

    private static ObjectNode resource(ResourceIdentity resourceIdentity) {
        ObjectNode resource = JSON.createObjectNode();
        resource.put("serviceName", resourceIdentity.serviceName());
        resource.put("environment", resourceIdentity.environment());
        resource.set("attributes", JSON.valueToTree(resourceIdentity.attributes()));
        return resource;
    }

    private static ArrayNode traces(CompletedSpanRecord record) {
        ObjectNode trace = JSON.createObjectNode();
        trace.put("traceId", record.traceId());
        trace.put("rootSpanId", record.spanId());
        trace.put("startedAt", record.startedAt().toString());
        trace.put("endedAt", record.endedAt().toString());
        trace.set("status", status(record.status()));
        trace.put("completion", "COMPLETE");
        trace.set("attributes", JSON.createObjectNode());
        trace.set("spans", JSON.createArrayNode().add(span(record)));
        return JSON.createArrayNode().add(trace);
    }

    private static ObjectNode span(CompletedSpanRecord record) {
        ObjectNode span = JSON.createObjectNode();
        span.put("spanId", record.spanId());
        putIfPresent(span, "parentSpanId", record.parentSpanId());
        putIfPresent(span, "traceFlags", record.traceFlags());
        span.put("type", record.type());
        span.put("kind", record.kind());
        span.put("name", record.name());
        span.put("startedAt", record.startedAt().toString());
        span.put("endedAt", record.endedAt().toString());
        span.set("status", status(record.status()));
        if (record.errorType() != null) {
            span.set("error", JSON.createObjectNode().put("type", record.errorType()));
        }
        span.set("attributes", JSON.valueToTree(record.attributes()));
        span.set("events", JSON.createArrayNode());
        span.set("links", JSON.createArrayNode());
        span.set("input", content(record.input()));
        span.set("output", content(record.output()));
        return span;
    }

    private static ObjectNode status(String code) {
        return JSON.createObjectNode().put("code", code);
    }

    private static ObjectNode content(CaptureContent content) {
        ObjectNode serialized = JSON.createObjectNode().put("state", content.state());
        if (content.value() != null) {
            serialized.put("mediaType", content.mediaType());
            serialized.put("value", content.value());
        }
        return serialized;
    }

    private static void putIfPresent(ObjectNode node, String field, String value) {
        if (value != null) {
            node.put(field, value);
        }
    }
}
