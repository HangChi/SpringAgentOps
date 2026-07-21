package io.springagentops.sdk.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.springagentops.sdk.ContentCandidate;
import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.RedactionResult;

public final class DefaultContentRedactor implements ContentRedactor {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String REPLACEMENT = "[REDACTED]";
    private static final int MAX_JSON_NESTING = 64;
    private static final Pattern LEADING_INLINE_FLAGS =
            Pattern.compile("^\\(\\?[idmsuxU]+(?:-[idmsuxU]+)?\\)");

    private final Set<String> fixedFieldNames;
    private final List<CompiledJsonPath> jsonPaths;
    private final Set<String> headerNames;
    private final Set<String> queryParameterNames;
    private final List<Pattern> regex;

    public DefaultContentRedactor(RedactionRules rules) {
        this.fixedFieldNames = new HashSet<>();
        rules.fixedFieldNames().stream()
                .map(name -> name.toLowerCase(Locale.ROOT))
                .forEach(fixedFieldNames::add);
        this.jsonPaths = compileJsonPaths(rules.jsonPaths());
        this.headerNames = lowerCaseSet(rules.headerNames());
        this.queryParameterNames = lowerCaseSet(rules.queryParameterNames());
        this.regex = compileRegex(rules.regex());
    }

    @Override
    public RedactionResult redact(ContentCandidate candidate) {
        try {
            return switch (candidate.format()) {
                case TEXT -> captured(candidate, applyRegex(candidate.value()));
                case JSON -> captured(candidate, redactJson(candidate.value()));
                case HTTP_HEADERS -> captured(candidate, redactHeaders(candidate.value()));
                case URI -> captured(candidate, redactUri(candidate.value()));
            };
        }
        catch (ContentLimitException exception) {
            return new RedactionResult.NotCaptured(RedactionResult.Reason.LIMIT_EXCEEDED);
        }
        catch (RuntimeException exception) {
            return new RedactionResult.NotCaptured(RedactionResult.Reason.REDACTION_FAILED);
        }
    }

    private RedactionResult captured(ContentCandidate candidate, String value) {
        return new RedactionResult.Captured(candidate.mediaType(), value);
    }

    private String redactJson(String value) {
        try {
            JsonNode root = redactNode(JSON.readTree(value), 0);
            jsonPaths.forEach(path -> path.redact(root, REPLACEMENT));
            return JSON.writeValueAsString(root);
        }
        catch (java.io.IOException exception) {
            throw new IllegalArgumentException("Cannot process content", exception);
        }
    }

    private JsonNode redactNode(JsonNode node, int depth) {
        if (depth > MAX_JSON_NESTING) {
            throw new ContentLimitException();
        }
        if (node instanceof ObjectNode object) {
            List<String> fields = new java.util.ArrayList<>();
            object.fieldNames().forEachRemaining(fields::add);
            for (String field : fields) {
                if (fixedFieldNames.contains(field.toLowerCase(Locale.ROOT))) {
                    object.set(field, TextNode.valueOf(REPLACEMENT));
                }
                else {
                    object.set(field, redactNode(object.get(field), depth + 1));
                }
            }
        }
        else if (node instanceof ArrayNode array) {
            for (int index = 0; index < array.size(); index++) {
                array.set(index, redactNode(array.get(index), depth + 1));
            }
        }
        else if (node instanceof TextNode text) {
            return TextNode.valueOf(applyRegex(text.textValue()));
        }
        return node;
    }

    private String applyRegex(String value) {
        String redacted = value;
        for (Pattern pattern : regex) {
            redacted = pattern.matcher(redacted).replaceAll(REPLACEMENT);
        }
        return redacted;
    }

    private String redactHeaders(String value) {
        String separator = value.contains("\r\n") ? "\r\n" : "\n";
        String[] lines = value.split("\\r?\\n", -1);
        List<String> redacted = new java.util.ArrayList<>(lines.length);
        for (String line : lines) {
            if (line.isEmpty()) {
                redacted.add(line);
                continue;
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw new IllegalArgumentException("Malformed HTTP headers");
            }
            String name = line.substring(0, colon).trim();
            String result = headerNames.contains(name.toLowerCase(Locale.ROOT))
                    ? line.substring(0, colon) + ": " + REPLACEMENT
                    : line.substring(0, colon + 1)
                            + applyRegex(line.substring(colon + 1));
            redacted.add(result);
        }
        return String.join(separator, redacted);
    }

    private static Set<String> lowerCaseSet(List<String> values) {
        Set<String> lowered = new HashSet<>();
        values.stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .forEach(lowered::add);
        return lowered;
    }

    private String redactUri(String value) {
        java.net.URI uri = java.net.URI.create(value);
        String query = uri.getRawQuery();
        if (query == null) {
            return applyRegex(value);
        }
        List<String> parameters = new java.util.ArrayList<>();
        for (String parameter : query.split("&", -1)) {
            int equals = parameter.indexOf('=');
            String rawName = equals < 0 ? parameter : parameter.substring(0, equals);
            String name = java.net.URLDecoder.decode(
                    rawName, java.nio.charset.StandardCharsets.UTF_8);
            if (queryParameterNames.contains(name.toLowerCase(Locale.ROOT))) {
                parameters.add(rawName + "=" + REPLACEMENT);
            }
            else {
                parameters.add(applyRegex(parameter));
            }
        }
        int queryStart = value.indexOf('?');
        int fragmentStart = value.indexOf('#', queryStart);
        String suffix = fragmentStart < 0 ? "" : value.substring(fragmentStart);
        return value.substring(0, queryStart + 1) + String.join("&", parameters) + suffix;
    }

    private static List<CompiledJsonPath> compileJsonPaths(List<String> expressions) {
        try {
            return expressions.stream().map(CompiledJsonPath::compile).toList();
        }
        catch (RuntimeException exception) {
            throw new RedactionConfigurationException(
                    "springagentops.capture.redaction.json-path");
        }
    }

    private static List<Pattern> compileRegex(List<String> expressions) {
        try {
            for (String expression : expressions) {
                if (unsafeRegex(expression)) {
                    throw new IllegalArgumentException("Unsafe regex");
                }
            }
            return expressions.stream().map(Pattern::compile).toList();
        }
        catch (RuntimeException exception) {
            throw new RedactionConfigurationException(
                    "springagentops.capture.redaction.regex");
        }
    }

    private static boolean unsafeRegex(String expression) {
        String checked = expression;
        java.util.regex.Matcher inlineFlags = LEADING_INLINE_FLAGS.matcher(checked);
        while (inlineFlags.find()) {
            checked = checked.substring(inlineFlags.end());
            inlineFlags = LEADING_INLINE_FLAGS.matcher(checked);
        }
        if (checked.contains("(?") || expression.matches(".*\\\\[1-9].*")) {
            return true;
        }
        return checked.matches(".*\\([^)]*[+*][^)]*\\)[+*?{].*");
    }

    private static final class ContentLimitException extends RuntimeException {
    }
}
