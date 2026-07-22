package io.springagentops.evaluation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import com.networknt.schema.InputFormat;
import com.networknt.schema.OutputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.output.OutputUnit;

public final class BuiltInEvaluators {
    public static final String VERSION = "1.0.0";
    private BuiltInEvaluators() { }

    public static EvaluatorRegistry registry(ObjectMapper json) {
        return new EvaluatorRegistry(List.of(
                new ExactMatch(json), new Contains(json), new RegexMatch(json),
                new JsonSchemaMatch(json), new ToolCalled(json), new ToolSequence(json),
                new MaxLatency(json), new MaxTokenUsage(json), new MaxEstimatedCost(json)), json);
    }

    private abstract static class Base implements EvaluatorPlugin {
        final ObjectMapper json;
        Base(ObjectMapper json) { this.json = json; }
        @Override public String version() { return VERSION; }
        ObjectNode details() { return json.createObjectNode(); }
        void object(JsonNode config, Set<String> allowed) {
            if (config == null || !config.isObject()) throw new IllegalArgumentException("config must be an object");
            config.propertyStream().forEach(entry -> {
                if (!allowed.contains(entry.getKey())) throw new IllegalArgumentException("unknown config field");
            });
        }
        boolean bool(JsonNode config, String field, boolean fallback) {
            if (!config.has(field)) return fallback;
            if (!config.path(field).isBoolean()) throw new IllegalArgumentException(field + " must be boolean");
            return config.path(field).asBoolean();
        }
        long nonNegativeLong(JsonNode config, String field) {
            JsonNode value = config.path(field);
            if (!value.isIntegralNumber() || !value.canConvertToLong() || value.asLong() < 0) {
                throw new IllegalArgumentException(field + " must be a non-negative integer");
            }
            return value.asLong();
        }
        EvaluatorResult missingActual(String type) {
            return EvaluatorResult.error("EV_" + type + "_ACTUAL_MISSING", details());
        }
    }

    private static final class ExactMatch extends Base {
        ExactMatch(ObjectMapper json) { super(json); }
        @Override public String type() { return "EXACT_MATCH"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("trim", "caseInsensitive", "jsonStructural"));
            bool(config, "trim", false); bool(config, "caseInsensitive", false); bool(config, "jsonStructural", false);
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            try { validate(config); } catch (RuntimeException error) {
                return EvaluatorResult.error("EV_EXACT_MATCH_INVALID_CONFIG", details());
            }
            if (input.expected() == null) return EvaluatorResult.error("EV_EXACT_MATCH_EXPECTED_MISSING", details());
            if (input.actual() == null) return missingActual(type());
            boolean structural = bool(config, "jsonStructural", false);
            boolean matches;
            if (structural) {
                matches = input.expected().equals(input.actual());
            } else {
                if (!input.expected().isTextual() || !input.actual().isTextual()) {
                    return EvaluatorResult.error("EV_EXACT_MATCH_TYPE_UNSUPPORTED", details());
                }
                String expected = input.expected().textValue();
                String actual = input.actual().textValue();
                if (bool(config, "trim", false)) { expected = expected.strip(); actual = actual.strip(); }
                if (bool(config, "caseInsensitive", false)) {
                    expected = expected.toLowerCase(Locale.ROOT); actual = actual.toLowerCase(Locale.ROOT);
                }
                matches = expected.equals(actual);
            }
            return matches ? EvaluatorResult.pass("EV_EXACT_MATCH_MATCH", details().put("matched", true))
                    : EvaluatorResult.fail("EV_EXACT_MATCH_MISMATCH", details().put("matched", false));
        }
    }

    private static final class Contains extends Base {
        Contains(ObjectMapper json) { super(json); }
        @Override public String type() { return "CONTAINS"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("caseInsensitive")); bool(config, "caseInsensitive", false);
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            try { validate(config); } catch (RuntimeException error) {
                return EvaluatorResult.error("EV_CONTAINS_INVALID_CONFIG", details());
            }
            if (input.expected() == null) return EvaluatorResult.error("EV_CONTAINS_EXPECTED_MISSING", details());
            if (input.actual() == null) return missingActual(type());
            if (!input.expected().isTextual() || !input.actual().isTextual()) {
                return EvaluatorResult.error("EV_CONTAINS_TYPE_UNSUPPORTED", details());
            }
            String expected = input.expected().textValue();
            String actual = input.actual().textValue();
            if (expected.isEmpty()) return EvaluatorResult.error("EV_CONTAINS_EXPECTED_EMPTY", details());
            if (bool(config, "caseInsensitive", false)) {
                expected = expected.toLowerCase(Locale.ROOT); actual = actual.toLowerCase(Locale.ROOT);
            }
            boolean found = actual.contains(expected);
            return found ? EvaluatorResult.pass("EV_CONTAINS_FOUND", details().put("found", true))
                    : EvaluatorResult.fail("EV_CONTAINS_NOT_FOUND", details().put("found", false));
        }
    }

    private static final class RegexMatch extends Base {
        private static final int MAX_PATTERN_CODE_POINTS = 1024;
        private static final int HARD_MAX_INPUT_CODE_POINTS = 20_000;
        RegexMatch(ObjectMapper json) { super(json); }
        @Override public String type() { return "REGEX_MATCH"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("pattern", "mode", "maxInputCodePoints"));
            if (!config.path("pattern").isTextual() || config.path("pattern").asText().isEmpty()) {
                throw new IllegalArgumentException("pattern is required");
            }
            String mode = config.path("mode").asText();
            if (!("FULL".equals(mode) || "PARTIAL".equals(mode))) throw new IllegalArgumentException("mode is required");
            int maximum = config.path("maxInputCodePoints").asInt(10_000);
            if (maximum < 1 || maximum > HARD_MAX_INPUT_CODE_POINTS) throw new IllegalArgumentException("input limit invalid");
            if (config.path("pattern").asText().codePointCount(0, config.path("pattern").asText().length())
                    > MAX_PATTERN_CODE_POINTS) throw new IllegalArgumentException("pattern limit exceeded");
            Pattern.compile(config.path("pattern").asText());
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            String pattern = config.path("pattern").asText("");
            if (pattern.codePointCount(0, pattern.length()) > MAX_PATTERN_CODE_POINTS) {
                return EvaluatorResult.error("EV_REGEX_MATCH_PATTERN_LIMIT_EXCEEDED", details());
            }
            if (input.actual() == null) return missingActual(type());
            if (!input.actual().isTextual()) return EvaluatorResult.error("EV_REGEX_MATCH_TYPE_UNSUPPORTED", details());
            int limit = config.path("maxInputCodePoints").asInt(10_000);
            String actual = input.actual().textValue();
            if (actual.codePointCount(0, actual.length()) > limit) {
                return EvaluatorResult.error("EV_REGEX_MATCH_INPUT_LIMIT_EXCEEDED", details().put("maximum", limit));
            }
            try {
                validate(config);
                Pattern compiled = Pattern.compile(pattern);
                boolean match = "FULL".equals(config.path("mode").asText())
                        ? compiled.matcher(actual).matches() : compiled.matcher(actual).find();
                return match ? EvaluatorResult.pass("EV_REGEX_MATCH_MATCH", details().put("matched", true))
                        : EvaluatorResult.fail("EV_REGEX_MATCH_NO_MATCH", details().put("matched", false));
            } catch (PatternSyntaxException error) {
                return EvaluatorResult.error("EV_REGEX_MATCH_INVALID_PATTERN", details());
            } catch (RuntimeException error) {
                return EvaluatorResult.error("EV_REGEX_MATCH_INVALID_CONFIG", details());
            }
        }
    }

    private static final class JsonSchemaMatch extends Base {
        private static final int MAX_FAILURE_PATHS = 20;
        JsonSchemaMatch(ObjectMapper json) { super(json); }
        @Override public String type() { return "JSON_SCHEMA"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("schema"));
            if (!config.path("schema").isObject()) throw new IllegalArgumentException("schema is required");
            compile(config.path("schema"));
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            if (input.actual() == null) return missingActual(type());
            try {
                object(config, Set.of("schema"));
                if (!config.path("schema").isObject()) throw new IllegalArgumentException("schema is required");
                Schema schema = compile(config.path("schema"));
                OutputUnit output = schema.validate(input.actual().toString(), InputFormat.JSON,
                        OutputFormat.HIERARCHICAL,
                        context -> context.executionConfig(options -> options.formatAssertionsEnabled(true)));
                Set<String> paths = new LinkedHashSet<>();
                collectFailurePaths(output, paths);
                if (paths.isEmpty()) {
                    return EvaluatorResult.pass("EV_JSON_SCHEMA_VALID", details().put("totalFailures", 0));
                }
                int total = paths.size();
                var bounded = json.createArrayNode();
                paths.stream().limit(MAX_FAILURE_PATHS).forEach(bounded::add);
                ObjectNode details = details().put("totalFailures", total);
                details.set("failurePaths", bounded);
                details.put("truncated", total > MAX_FAILURE_PATHS);
                return EvaluatorResult.fail("EV_JSON_SCHEMA_MISMATCH", details);
            } catch (RuntimeException error) {
                return EvaluatorResult.error("EV_JSON_SCHEMA_INVALID_SCHEMA", details());
            }
        }
        private static Schema compile(JsonNode schema) {
            SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
            Schema metaSchema = registry.getSchema(
                    SchemaLocation.of("https://json-schema.org/draft/2020-12/schema"));
            OutputUnit metaResult = metaSchema.validate(schema.toString(), InputFormat.JSON,
                    OutputFormat.HIERARCHICAL);
            Set<String> schemaFailures = new LinkedHashSet<>();
            collectFailurePaths(metaResult, schemaFailures);
            if (!schemaFailures.isEmpty()) throw new IllegalArgumentException("invalid JSON Schema");
            return registry.getSchema(schema.toString(), InputFormat.JSON);
        }
        private static void collectFailurePaths(OutputUnit output, Set<String> paths) {
            if (output.getErrors() != null && !output.getErrors().isEmpty()) {
                String path = output.getInstanceLocation();
                paths.add(path == null || path.isBlank() ? "/" : path);
            }
            if (output.getDetails() != null) {
                output.getDetails().forEach(detail -> collectFailurePaths(detail, paths));
            }
        }
    }

    private static final class ToolCalled extends Base {
        ToolCalled(ObjectMapper json) { super(json); }
        @Override public String type() { return "TOOL_CALLED"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("name", "minCount", "maxCount"));
            if (!config.path("name").isTextual() || config.path("name").asText().isBlank()) {
                throw new IllegalArgumentException("name is required");
            }
            long minimum = config.has("minCount") ? nonNegativeLong(config, "minCount") : 1;
            long maximum = config.has("maxCount") ? nonNegativeLong(config, "maxCount") : Long.MAX_VALUE;
            if (maximum < minimum) throw new IllegalArgumentException("maxCount must be >= minCount");
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            try { validate(config); } catch (RuntimeException error) {
                return EvaluatorResult.error("EV_TOOL_CALLED_INVALID_CONFIG", details());
            }
            if (input.toolCalls() == null) return EvaluatorResult.error("EV_TOOL_CALLED_TRACE_MISSING", details());
            String name = config.path("name").asText();
            long count = input.toolCalls().stream().filter(call -> call.name().equals(name)).count();
            long minimum = config.path("minCount").asLong(1);
            long maximum = config.has("maxCount") ? config.path("maxCount").asLong() : Long.MAX_VALUE;
            ObjectNode details = details().put("count", count).put("minimum", minimum);
            if (maximum != Long.MAX_VALUE) details.put("maximum", maximum);
            return count >= minimum && count <= maximum
                    ? EvaluatorResult.pass("EV_TOOL_CALLED_COUNT_MATCH", details)
                    : EvaluatorResult.fail("EV_TOOL_CALLED_COUNT_MISMATCH", details);
        }
    }

    private static final class ToolSequence extends Base {
        ToolSequence(ObjectMapper json) { super(json); }
        @Override public String type() { return "TOOL_SEQUENCE"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("names", "allowInterleaving"));
            JsonNode names = config.path("names");
            if (!names.isArray() || names.isEmpty()) throw new IllegalArgumentException("names are required");
            names.forEach(name -> {
                if (!name.isTextual() || name.asText().isBlank()) throw new IllegalArgumentException("invalid tool name");
            });
            bool(config, "allowInterleaving", true);
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            try { validate(config); } catch (RuntimeException error) {
                return EvaluatorResult.error("EV_TOOL_SEQUENCE_INVALID_CONFIG", details());
            }
            if (input.toolCalls() == null) return EvaluatorResult.error("EV_TOOL_SEQUENCE_TRACE_MISSING", details());
            List<String> expected = new ArrayList<>();
            config.path("names").forEach(name -> expected.add(name.asText()));
            List<String> actual = input.toolCalls().stream()
                    .sorted(Comparator.comparingInt(EvaluatorInput.ToolCall::ordinal))
                    .map(EvaluatorInput.ToolCall::name).toList();
            boolean matched = bool(config, "allowInterleaving", true)
                    ? isSubsequence(expected, actual) : isContiguous(expected, actual);
            ObjectNode details = details().put("expectedCount", expected.size()).put("observedCount", actual.size())
                    .put("allowInterleaving", bool(config, "allowInterleaving", true));
            return matched ? EvaluatorResult.pass("EV_TOOL_SEQUENCE_MATCH", details)
                    : EvaluatorResult.fail("EV_TOOL_SEQUENCE_MISMATCH", details);
        }
        private static boolean isSubsequence(List<String> expected, List<String> actual) {
            int next = 0;
            for (String name : actual) if (next < expected.size() && expected.get(next).equals(name)) next++;
            return next == expected.size();
        }
        private static boolean isContiguous(List<String> expected, List<String> actual) {
            for (int start = 0; start + expected.size() <= actual.size(); start++) {
                if (actual.subList(start, start + expected.size()).equals(expected)) return true;
            }
            return false;
        }
    }

    private static final class MaxLatency extends Base {
        MaxLatency(ObjectMapper json) { super(json); }
        @Override public String type() { return "MAX_LATENCY"; }
        @Override public void validate(JsonNode config) { object(config, Set.of("maximumMs")); nonNegativeLong(config, "maximumMs"); }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            try { validate(config); } catch (RuntimeException error) { return EvaluatorResult.error("EV_MAX_LATENCY_INVALID_CONFIG", details()); }
            Long value = input.measurements().latencyMs();
            if (value == null) return EvaluatorResult.error("EV_MAX_LATENCY_MEASUREMENT_MISSING", details());
            long maximum = config.path("maximumMs").asLong();
            ObjectNode details = details().put("actualMs", value).put("maximumMs", maximum);
            return value <= maximum ? EvaluatorResult.pass("EV_MAX_LATENCY_WITHIN_LIMIT", details)
                    : EvaluatorResult.fail("EV_MAX_LATENCY_LIMIT_EXCEEDED", details);
        }
    }

    private static final class MaxTokenUsage extends Base {
        MaxTokenUsage(ObjectMapper json) { super(json); }
        @Override public String type() { return "MAX_TOKEN_USAGE"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("maximum", "dimension")); nonNegativeLong(config, "maximum");
            String dimension = config.path("dimension").asText("TOTAL");
            if (!Set.of("TOTAL", "INPUT", "OUTPUT").contains(dimension)) throw new IllegalArgumentException("invalid dimension");
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            try { validate(config); } catch (RuntimeException error) { return EvaluatorResult.error("EV_MAX_TOKEN_USAGE_INVALID_CONFIG", details()); }
            String dimension = config.path("dimension").asText("TOTAL");
            var measurements = input.measurements();
            Long value = switch (dimension) {
                case "INPUT" -> measurements.inputTokens();
                case "OUTPUT" -> measurements.outputTokens();
                default -> measurements.totalTokens() != null ? measurements.totalTokens()
                        : sum(measurements.inputTokens(), measurements.outputTokens());
            };
            if (value == null) return EvaluatorResult.error("EV_MAX_TOKEN_USAGE_MEASUREMENT_MISSING", details().put("dimension", dimension));
            long maximum = config.path("maximum").asLong();
            ObjectNode details = details().put("actual", value).put("maximum", maximum).put("dimension", dimension);
            return value <= maximum ? EvaluatorResult.pass("EV_MAX_TOKEN_USAGE_WITHIN_LIMIT", details)
                    : EvaluatorResult.fail("EV_MAX_TOKEN_USAGE_LIMIT_EXCEEDED", details);
        }
        private static Long sum(Long input, Long output) {
            if (input == null || output == null) return null;
            try { return Math.addExact(input, output); } catch (ArithmeticException error) { return null; }
        }
    }

    private static final class MaxEstimatedCost extends Base {
        MaxEstimatedCost(ObjectMapper json) { super(json); }
        @Override public String type() { return "MAX_ESTIMATED_COST"; }
        @Override public void validate(JsonNode config) {
            object(config, Set.of("maximumMicros", "currency")); nonNegativeLong(config, "maximumMicros");
            if (!config.path("currency").isTextual() || !config.path("currency").asText().matches("[A-Z]{3}")) {
                throw new IllegalArgumentException("currency must be ISO-4217 style code");
            }
        }
        @Override public EvaluatorResult evaluate(JsonNode config, EvaluatorInput input) {
            try { validate(config); } catch (RuntimeException error) { return EvaluatorResult.error("EV_MAX_ESTIMATED_COST_INVALID_CONFIG", details()); }
            var measurements = input.measurements();
            if (measurements.costMicros() == null || measurements.currency() == null) {
                return EvaluatorResult.error("EV_MAX_ESTIMATED_COST_MEASUREMENT_MISSING", details());
            }
            String currency = config.path("currency").asText();
            if (!currency.equals(measurements.currency())) {
                return EvaluatorResult.error("EV_MAX_ESTIMATED_COST_CURRENCY_MISMATCH",
                        details().put("expectedCurrency", currency).put("actualCurrency", measurements.currency()));
            }
            long maximum = config.path("maximumMicros").asLong();
            long value = measurements.costMicros();
            ObjectNode details = details().put("actualMicros", value).put("maximumMicros", maximum).put("currency", currency);
            return value <= maximum ? EvaluatorResult.pass("EV_MAX_ESTIMATED_COST_WITHIN_LIMIT", details)
                    : EvaluatorResult.fail("EV_MAX_ESTIMATED_COST_LIMIT_EXCEEDED", details);
        }
    }
}
