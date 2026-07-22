package io.springagentops.dataset;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Strict, bounded codec for the versioned Dataset JSONL contract. */
public final class DatasetJsonlCodec {

    private static final Set<String> FIELDS = Set.of(
            "id", "name", "input", "expectedOutput", "metadata", "tags", "enabled");

    private final ObjectMapper json;
    private final DatasetProperties limits;

    public DatasetJsonlCodec(ObjectMapper json, DatasetProperties limits) {
        this.json = json;
        this.limits = limits;
    }

    public ParseResult parse(InputStream input) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int total = 0;
            for (int read; (read = input.read(chunk)) != -1;) {
                total += read;
                if (total > limits.getMaxFileBytes()) {
                    return invalid(new LineError(0, "", "LIMIT", "file exceeds configured byte limit"));
                }
                bytes.write(chunk, 0, read);
            }
            return parse(bytes.toByteArray());
        }
        catch (IOException exception) {
            return invalid(new LineError(0, "", "INVALID_JSON", "unable to read JSONL input"));
        }
    }

    public ParseResult parse(byte[] bytes) {
        if (bytes.length > limits.getMaxFileBytes()) {
            return invalid(new LineError(0, "", "LIMIT", "file exceeds configured byte limit"));
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        }
        catch (CharacterCodingException exception) {
            return invalid(new LineError(0, "", "INVALID_JSON", "input is not valid UTF-8"));
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }

        List<TestCase> cases = new ArrayList<>();
        List<LineError> errors = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        int[] totalErrors = {0};
        String[] lines = text.split("\\r?\\n", -1);
        for (int index = 0; index < lines.length; index++) {
            long lineNumber = index + 1L;
            String line = lines[index];
            if (line.isBlank()) {
                continue;
            }
            if (line.getBytes(StandardCharsets.UTF_8).length > limits.getMaxLineBytes()) {
                add(errors, totalErrors, new LineError(
                        lineNumber, "", "LIMIT", "line exceeds configured byte limit"));
                continue;
            }
            JsonNode value;
            try {
                value = json.readTree(line);
            }
            catch (JsonProcessingException exception) {
                add(errors, totalErrors, new LineError(
                        lineNumber, "", "INVALID_JSON", "line is not valid JSON"));
                continue;
            }
            if (!value.isObject()) {
                add(errors, totalErrors, new LineError(
                        lineNumber, "", "TYPE", "each line must be a JSON object"));
                continue;
            }
            if (depth(value) > limits.getMaxJsonDepth()) {
                add(errors, totalErrors, new LineError(
                        lineNumber, "", "LIMIT", "JSON nesting exceeds configured limit"));
                continue;
            }
            ObjectNode object = (ObjectNode) value;
            int before = totalErrors[0];
            object.fieldNames().forEachRemaining(field -> {
                if (!FIELDS.contains(field)) {
                    add(errors, totalErrors, new LineError(lineNumber, "/" + pointer(field),
                            "UNKNOWN_FIELD", "unknown field"));
                }
            });
            String id = string(object, "id", false, lineNumber, errors, totalErrors);
            String name = string(object, "name", true, lineNumber, errors, totalErrors);
            if (!object.has("input")) {
                add(errors, totalErrors, new LineError(lineNumber, "/input", "REQUIRED", "field is required"));
            }
            JsonNode metadata = object.get("metadata");
            if (metadata == null) {
                metadata = json.createObjectNode();
            }
            else if (!metadata.isObject()) {
                add(errors, totalErrors, new LineError(lineNumber, "/metadata", "TYPE", "must be an object"));
            }
            else if (utf8Size(metadata) > limits.getMaxMetadataBytes()) {
                add(errors, totalErrors, new LineError(lineNumber, "/metadata", "LIMIT", "metadata is too large"));
            }
            List<String> tags = tags(object.get("tags"), lineNumber, errors, totalErrors);
            JsonNode enabledNode = object.get("enabled");
            boolean enabled = true;
            if (enabledNode != null) {
                if (!enabledNode.isBoolean()) {
                    add(errors, totalErrors, new LineError(lineNumber, "/enabled", "TYPE", "must be boolean"));
                }
                else {
                    enabled = enabledNode.booleanValue();
                }
            }
            if (id != null && !ids.add(id)) {
                add(errors, totalErrors, new LineError(lineNumber, "/id", "DUPLICATE_ID", "id is duplicated"));
            }
            if (cases.size() >= limits.getMaxCases()) {
                add(errors, totalErrors, new LineError(lineNumber, "", "LIMIT", "case count exceeds configured limit"));
            }
            if (before == totalErrors[0]) {
                cases.add(new TestCase(
                        id == null ? UUID.randomUUID().toString() : id,
                        name,
                        object.get("input").deepCopy(),
                        object.has("expectedOutput") ? object.get("expectedOutput").deepCopy() : null,
                        metadata.deepCopy(),
                        tags,
                        enabled));
            }
        }
        return new ParseResult(List.copyOf(cases), List.copyOf(errors), totalErrors[0], digest(bytes));
    }

    public byte[] export(List<TestCase> source) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        source.stream().sorted((left, right) -> compareUtf8(left.id(), right.id())).forEach(testCase -> {
            ObjectNode line = json.createObjectNode();
            line.put("id", testCase.id());
            line.put("name", testCase.name());
            line.set("input", testCase.input());
            if (testCase.expectedOutput() != null) {
                line.set("expectedOutput", testCase.expectedOutput());
            }
            line.set("metadata", testCase.metadata());
            ArrayNode tags = line.putArray("tags");
            testCase.tags().forEach(tags::add);
            line.put("enabled", testCase.enabled());
            try {
                output.write(json.writeValueAsBytes(line));
                output.write('\n');
            }
            catch (IOException exception) {
                throw new IllegalStateException("unable to encode validated test case", exception);
            }
        });
        return output.toByteArray();
    }

    private List<String> tags(
            JsonNode node, long line, List<LineError> errors, int[] totalErrors) {
        if (node == null) {
            return List.of();
        }
        if (!node.isArray()) {
            add(errors, totalErrors, new LineError(line, "/tags", "TYPE", "must be an array"));
            return List.of();
        }
        if (node.size() > limits.getMaxTags()) {
            add(errors, totalErrors, new LineError(line, "/tags", "LIMIT", "too many tags"));
        }
        LinkedHashMap<String, String> normalized = new LinkedHashMap<>();
        for (int index = 0; index < node.size(); index++) {
            JsonNode tag = node.get(index);
            if (!tag.isTextual() || tag.textValue().isBlank()) {
                add(errors, totalErrors, new LineError(
                        line, "/tags/" + index, "TYPE", "tag must be a non-blank string"));
                continue;
            }
            String display = tag.textValue().trim();
            normalized.putIfAbsent(display.toLowerCase(Locale.ROOT), display);
        }
        return List.copyOf(normalized.values());
    }

    private String string(
            ObjectNode object,
            String field,
            boolean required,
            long line,
            List<LineError> errors,
            int[] totalErrors) {
        JsonNode value = object.get(field);
        if (value == null) {
            if (required) {
                add(errors, totalErrors, new LineError(line, "/" + field, "REQUIRED", "field is required"));
            }
            return null;
        }
        if (!value.isTextual() || value.textValue().isBlank()) {
            add(errors, totalErrors, new LineError(line, "/" + field, "TYPE", "must be a non-blank string"));
            return null;
        }
        int max = field.equals("name") ? 256 : 128;
        if (value.textValue().length() > max) {
            add(errors, totalErrors, new LineError(line, "/" + field, "LIMIT", "value is too long"));
            return null;
        }
        return value.textValue();
    }

    private static int depth(JsonNode node) {
        if (!node.isContainerNode() || node.isEmpty()) {
            return 1;
        }
        int maximum = 0;
        for (JsonNode child : node) {
            maximum = Math.max(maximum, depth(child));
        }
        return maximum + 1;
    }

    private int utf8Size(JsonNode node) {
        try {
            return json.writeValueAsBytes(node).length;
        }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String pointer(String field) {
        return field.replace("~", "~0").replace("/", "~1");
    }

    private static int compareUtf8(String left, String right) {
        return java.util.Arrays.compareUnsigned(
                left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8));
    }

    private void add(List<LineError> errors, int[] totalErrors, LineError error) {
        totalErrors[0]++;
        if (errors.size() < limits.getMaxValidationErrors()) {
            errors.add(error);
        }
    }

    private static ParseResult invalid(LineError error) {
        return new ParseResult(List.of(), List.of(error), 1, new byte[32]);
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        }
        catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record TestCase(
            String id,
            String name,
            JsonNode input,
            JsonNode expectedOutput,
            JsonNode metadata,
            List<String> tags,
            boolean enabled) {
        public TestCase {
            tags = List.copyOf(tags);
        }
    }

    public record LineError(long line, String path, String code, String message) { }

    public record ParseResult(
            List<TestCase> cases, List<LineError> errors, int totalErrors, byte[] digest) {
        public ParseResult {
            cases = List.copyOf(cases);
            errors = List.copyOf(errors);
            digest = digest.clone();
        }
        public boolean valid() { return totalErrors == 0; }
        @Override public byte[] digest() { return digest.clone(); }
    }
}
