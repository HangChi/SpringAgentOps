package io.springagentops.ingestion.internal;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.InputFormat;
import com.networknt.schema.OutputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.output.OutputUnit;

/** Loads the 001 contract as the single validation source of truth. */
public final class TraceContractValidator {

    private static final String CONTRACT = "contracts/001/trace.schema.json";
    private static final int MAX_CONTENT_BYTES = 64 * 1024;
    private static final int MAX_BATCH_CONTENT_BYTES = 1024 * 1024;
    private static final int MAX_BATCH_SPANS = 5000;
    private final ObjectMapper json;
    private final Schema batchEnvelopeSchema;
    private final Schema traceEnvelopeSchema;
    private final Schema spanSchema;

    public TraceContractValidator(ObjectMapper json) {
        this.json = json;
        JsonNode contract = loadContract(json);
        this.batchEnvelopeSchema = schema(contractFor(contract, "TraceBatch", true));
        this.traceEnvelopeSchema = schema(contractFor(contract, "TraceEnvelope", true));
        this.spanSchema = schema(contractFor(contract, "Span", false));
    }

    public List<Violation> validateBatchEnvelope(JsonNode batch) {
        return validate(batchEnvelopeSchema, batch, "");
    }

    public List<Violation> validateTraceEnvelope(JsonNode trace, int traceIndex) {
        return validate(traceEnvelopeSchema, trace, "/traces/" + traceIndex);
    }

    public List<Violation> validateBatchSemantics(JsonNode batch) {
        List<Violation> failures = new ArrayList<>();
        batch.path("resource").path("attributes").properties().forEach(entry -> {
            String normalized = entry.getKey().toLowerCase(java.util.Locale.ROOT);
            if (normalized.equals("authorization")
                    || normalized.equals("cookie")
                    || normalized.equals("apikey")) {
                failures.add(new Violation(
                        "SENSITIVE_RESOURCE_ATTRIBUTE",
                        "Resource attributes must not contain credential fields",
                        "/resource/attributes/" + escape(entry.getKey())));
            }
        });

        int spans = 0;
        int contentBytes = 0;
        for (JsonNode trace : batch.path("traces")) {
            spans += trace.path("spans").size();
            for (JsonNode span : trace.path("spans")) {
                contentBytes += contentBytes(span.path("input"));
                contentBytes += contentBytes(span.path("output"));
                contentBytes += contentBytes(span.path("error").path("stackTrace"));
            }
        }
        if (contentBytes > MAX_BATCH_CONTENT_BYTES) {
            failures.add(new Violation(
                    "BATCH_CONTENT_LIMIT_EXCEEDED",
                    "serialized Content values exceed the 1 MiB batch limit",
                    "/traces"));
        }
        if (spans > MAX_BATCH_SPANS) {
            failures.add(new Violation(
                    "BATCH_SPAN_LIMIT_EXCEEDED",
                    "the batch exceeds the 5000 Span limit",
                    "/traces"));
        }
        return List.copyOf(failures);
    }

    public List<Violation> validateSpan(JsonNode span, int traceIndex, int spanIndex) {
        return validate(
                spanSchema,
                span,
                "/traces/" + traceIndex + "/spans/" + spanIndex);
    }

    public List<Violation> validateTraceSemantics(JsonNode trace, int traceIndex) {
        List<Violation> failures = new ArrayList<>();
        if (endsBefore(trace.path("startedAt"), trace.path("endedAt"))) {
            failures.add(new Violation(
                    "INVALID_TRACE_TIME_RANGE",
                    "endedAt must not be before startedAt",
                    "/traces/" + traceIndex + "/endedAt"));
        }
        Set<String> spanIds = new HashSet<>();
        for (int spanIndex = 0; spanIndex < trace.path("spans").size(); spanIndex++) {
            JsonNode span = trace.path("spans").path(spanIndex);
            String spanId = span.path("spanId").asText();
            if (!spanId.isBlank() && !spanIds.add(spanId)) {
                failures.add(new Violation(
                        "DUPLICATE_SPAN_ID_IN_TRACE",
                        "spanId must be unique within a trace envelope",
                        "/traces/" + traceIndex + "/spans/" + spanIndex + "/spanId"));
            }
        }
        if ("COMPLETE".equals(trace.path("completion").asText())
                && !spanIds.contains(trace.path("rootSpanId").asText())) {
            failures.add(new Violation(
                    "ROOT_SPAN_NOT_IN_ENVELOPE",
                    "rootSpanId must identify a span in a COMPLETE trace",
                    "/traces/" + traceIndex + "/rootSpanId"));
        }
        return List.copyOf(failures);
    }

    public List<Violation> validateSpanSemantics(
            JsonNode span, int traceIndex, int spanIndex) {
        String base = "/traces/" + traceIndex + "/spans/" + spanIndex;
        List<Violation> failures = new ArrayList<>();
        if (endsBefore(span.path("startedAt"), span.path("endedAt"))) {
            failures.add(new Violation(
                    "INVALID_SPAN_TIME_RANGE",
                    "endedAt must not be before startedAt",
                    base + "/endedAt"));
        }
        if (span.path("spanId").asText().equals(span.path("parentSpanId").asText())
                && span.hasNonNull("parentSpanId")) {
            failures.add(new Violation(
                    "SPAN_SELF_PARENT",
                    "a span cannot be its own parent",
                    base + "/parentSpanId"));
        }
        addContentLimit(failures, span.path("input"), base + "/input/value");
        addContentLimit(failures, span.path("output"), base + "/output/value");
        addContentLimit(
                failures,
                span.path("error").path("stackTrace"),
                base + "/error/stackTrace/value");
        return List.copyOf(failures);
    }

    private void addContentLimit(
            List<Violation> failures, JsonNode content, String path) {
        if (contentBytes(content) > MAX_CONTENT_BYTES) {
            failures.add(new Violation(
                    "CONTENT_LIMIT_EXCEEDED",
                    "the serialized Content value exceeds 64 KiB",
                    path));
        }
    }

    private int contentBytes(JsonNode content) {
        if (!"CAPTURED".equals(content.path("state").asText()) || !content.has("value")) {
            return 0;
        }
        try {
            return json.writeValueAsBytes(content.get("value")).length;
        }
        catch (IOException exception) {
            throw new UncheckedIOException("Cannot measure Content value", exception);
        }
    }

    private static String escape(String pointerSegment) {
        return pointerSegment.replace("~", "~0").replace("/", "~1");
    }

    private static boolean endsBefore(JsonNode startedAt, JsonNode endedAt) {
        try {
            return Instant.parse(endedAt.asText()).isBefore(Instant.parse(startedAt.asText()));
        }
        catch (DateTimeParseException exception) {
            return false;
        }
    }

    private static ObjectNode contractFor(
            JsonNode contract, String definition, boolean ignoreNestedItems) {
        ObjectNode copy = contract.deepCopy();
        if (ignoreNestedItems) {
            ObjectNode selected = copy.path("$defs").path(definition).deepCopy();
            ObjectNode collection = (ObjectNode) selected.path("properties")
                    .path(definition.equals("TraceBatch") ? "traces" : "spans");
            collection.set("items", BooleanNode.TRUE);
            ((ObjectNode) copy.path("$defs")).set(definition + "Boundary", selected);
            copy.put("$ref", "#/$defs/" + definition + "Boundary");
        }
        else {
            copy.put("$ref", "#/$defs/" + definition);
        }
        return copy;
    }

    private static Schema schema(JsonNode contract) {
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12);
        return registry.getSchema(contract.toString(), InputFormat.JSON);
    }

    private static List<Violation> validate(Schema schema, JsonNode value, String prefix) {
        OutputUnit output = schema.validate(
                value.toString(),
                InputFormat.JSON,
                OutputFormat.HIERARCHICAL,
                context -> context.executionConfig(config -> config.formatAssertionsEnabled(true)));
        Set<SchemaFailure> failures = new LinkedHashSet<>();
        collect(output, failures);
        return failures.stream()
                .map(failure -> toViolation(failure, prefix))
                .toList();
    }

    private static void collect(OutputUnit output, Set<SchemaFailure> failures) {
        if (output.getErrors() != null) {
            output.getErrors().keySet().forEach(keyword -> failures.add(
                    new SchemaFailure(keyword, output.getInstanceLocation())));
        }
        if (output.getDetails() != null) {
            output.getDetails().forEach(detail -> collect(detail, failures));
        }
    }

    private static Violation toViolation(SchemaFailure failure, String prefix) {
        String path = prefix + failure.path();
        String code;
        String message;
        if (path.endsWith("/spanId")) {
            code = "INVALID_SPAN_ID";
            message = "spanId must be a non-zero 16-character lowercase hexadecimal value";
        }
        else if (path.endsWith("/traceId")) {
            code = "INVALID_TRACE_ID";
            message = "traceId must be a non-zero 32-character lowercase hexadecimal value";
        }
        else {
            code = prefix.isEmpty() ? "INVALID_BATCH" : "INVALID_TRACE_ITEM";
            message = "The value violates the Trace Event contract (" + failure.keyword() + ")";
        }
        return new Violation(code, message, path);
    }

    private static JsonNode loadContract(ObjectMapper json) {
        try (InputStream input = TraceContractValidator.class.getClassLoader()
                .getResourceAsStream(CONTRACT)) {
            if (input == null) {
                throw new IllegalStateException("Missing 001 Trace schema: " + CONTRACT);
            }
            return json.readTree(input);
        }
        catch (IOException exception) {
            throw new UncheckedIOException("Cannot read 001 Trace schema", exception);
        }
    }

    private record SchemaFailure(String keyword, String path) {
    }

    public record Violation(String code, String message, String path) {
    }
}
