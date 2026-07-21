package io.springagentops.sdk.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.InputFormat;
import com.networknt.schema.OutputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.output.OutputUnit;

final class TraceContractFixtures {

    private static final String SCHEMA = "contracts/001/trace.schema.json";
    private static final String VECTORS = "contracts/001/test-vectors.json";
    private static final String VALID_FIXTURE = "contracts/001/examples/valid-trace-batch.json";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Schema schema;
    private final JsonNode canonicalFixture;
    private final JsonNode vectors;

    private TraceContractFixtures(Schema schema, JsonNode canonicalFixture, JsonNode vectors) {
        this.schema = schema;
        this.canonicalFixture = canonicalFixture;
        this.vectors = vectors;
    }

    static TraceContractFixtures load() {
        JsonNode schemaNode = readJson(SCHEMA);
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
        Schema schema = registry.getSchema(schemaNode.toString(), InputFormat.JSON);
        return new TraceContractFixtures(schema, readJson(VALID_FIXTURE), readJson(VECTORS));
    }

    JsonNode canonicalFixture() {
        return canonicalFixture.deepCopy();
    }

    List<ContractCase> positiveCases() {
        return cases("positiveCases");
    }

    List<ContractCase> schemaCases() {
        return cases("schemaCases");
    }

    JsonNode payloadFor(ContractCase testCase) {
        ObjectNode payload = canonicalFixture.deepCopy();
        JsonNode definition = testCase.definition();
        if (definition.hasNonNull("builder")) {
            applyBuilder(payload, definition.path("builder").asText());
        }
        for (JsonNode mutation : definition.path("mutations")) {
            applyMutation(payload, mutation);
        }
        return payload;
    }

    List<SchemaViolation> validate(JsonNode payload) {
        OutputUnit output = schema.validate(
                payload.toString(), InputFormat.JSON, OutputFormat.HIERARCHICAL,
                executionContext -> executionContext.executionConfig(
                        config -> config.formatAssertionsEnabled(true)));
        Set<SchemaViolation> violations = new LinkedHashSet<>();
        collectViolations(output, violations);
        return List.copyOf(violations);
    }

    private static void collectViolations(OutputUnit output, Set<SchemaViolation> violations) {
        if (output.getErrors() != null) {
            output.getErrors().keySet().forEach(keyword -> violations.add(
                    new SchemaViolation(keyword, output.getInstanceLocation())));
        }
        // NetworkNT reports failed anyOf branches but omits the parent applicator error.
        if (!output.isValid() && isDirectAnyOfBranch(output.getEvaluationPath())) {
            violations.add(new SchemaViolation("anyOf", output.getInstanceLocation()));
        }
        if (output.getDetails() != null) {
            output.getDetails().forEach(detail -> collectViolations(detail, violations));
        }
    }

    private static boolean isDirectAnyOfBranch(String evaluationPath) {
        return evaluationPath != null
                && evaluationPath.matches(".*/anyOf/\\d+(?:/\\$ref)?$");
    }

    private List<ContractCase> cases(String field) {
        List<ContractCase> result = new ArrayList<>();
        for (JsonNode definition : vectors.path(field)) {
            result.add(new ContractCase(
                    definition.path("name").asText(),
                    definition.path("expectedKeyword").asText(),
                    definition.path("expectedPath").asText(),
                    definition));
        }
        return List.copyOf(result);
    }

    private static void applyMutation(ObjectNode payload, JsonNode mutation) {
        String operation = requiredText(mutation, "op");
        String path = requiredText(mutation, "path");
        JsonPointer pointer = JsonPointer.compile(path);
        JsonNode parent = payload.at(pointer.head());
        JsonPointer leaf = pointer.last();

        if (parent.isObject()) {
            mutateObject((ObjectNode) parent, leaf.getMatchingProperty(), operation, mutation);
            return;
        }
        if (parent.isArray()) {
            mutateArray((ArrayNode) parent, leaf.getMatchingIndex(), operation, mutation);
            return;
        }
        throw new IllegalArgumentException("Mutation parent does not exist for " + path);
    }

    private static void mutateObject(
            ObjectNode parent, String field, String operation, JsonNode mutation) {
        switch (operation) {
            case "add", "replace" -> parent.set(field, requiredValue(mutation).deepCopy());
            case "remove" -> parent.remove(field);
            default -> throw new IllegalArgumentException("Unsupported mutation operation: " + operation);
        }
    }

    private static void mutateArray(
            ArrayNode parent, int index, String operation, JsonNode mutation) {
        switch (operation) {
            case "replace" -> parent.set(index, requiredValue(mutation).deepCopy());
            case "add" -> parent.insert(index, requiredValue(mutation).deepCopy());
            case "remove" -> parent.remove(index);
            default -> throw new IllegalArgumentException("Unsupported mutation operation: " + operation);
        }
    }

    private static void applyBuilder(ObjectNode payload, String builder) {
        switch (builder) {
            case "traceCountOverLimit" -> buildTraceCountOverLimit(payload);
            case "attributeCountOverLimit" -> buildAttributeCountOverLimit(payload);
            default -> throw new IllegalArgumentException("Unsupported schema builder: " + builder);
        }
    }

    private static void buildTraceCountOverLimit(ObjectNode payload) {
        ObjectNode template = (ObjectNode) payload.path("traces").path(0);
        ArrayNode traces = JSON.createArrayNode();
        for (int index = 1; index <= 101; index++) {
            ObjectNode trace = template.deepCopy();
            trace.put("traceId", "%032x".formatted(index));
            traces.add(trace);
        }
        payload.set("traces", traces);
    }

    private static void buildAttributeCountOverLimit(ObjectNode payload) {
        ObjectNode attributes = JSON.createObjectNode();
        for (int index = 0; index < 129; index++) {
            attributes.put("vendor.attribute." + index, index);
        }
        ((ObjectNode) payload.at("/traces/0/spans/0")).set("attributes", attributes);
    }

    private static JsonNode readJson(String resource) {
        try (InputStream input = TraceContractFixtures.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing contract test resource: " + resource);
            }
            return JSON.readTree(input);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read contract test resource: " + resource, exception);
        }
    }

    private static String requiredText(JsonNode node, String field) {
        String value = node.path(field).textValue();
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing text field: " + field);
        }
        return value;
    }

    private static JsonNode requiredValue(JsonNode mutation) {
        if (!mutation.has("value")) {
            throw new IllegalArgumentException("Mutation requires value");
        }
        return mutation.get("value");
    }

    record ContractCase(
            String name,
            String expectedKeyword,
            String expectedPath,
            JsonNode definition) {
    }

    record SchemaViolation(String keyword, String instanceLocation) {
    }
}
