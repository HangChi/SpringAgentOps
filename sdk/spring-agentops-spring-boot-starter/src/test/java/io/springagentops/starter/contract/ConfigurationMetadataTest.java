package io.springagentops.starter.contract;

import java.io.InputStream;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class ConfigurationMetadataTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void exposesEveryApprovedPropertyWithDescriptionsTypesAndDefaults()
            throws Exception {
        JsonNode root = metadata();
        Map<String, String> types = Map.ofEntries(
                Map.entry("springagentops.enabled", "java.lang.Boolean"),
                Map.entry("springagentops.endpoint", "java.lang.String"),
                Map.entry("springagentops.api-key", "java.lang.String"),
                Map.entry("springagentops.environment", "java.lang.String"),
                Map.entry("springagentops.service-name", "java.lang.String"),
                Map.entry("springagentops.shutdown-timeout", "java.time.Duration"),
                Map.entry("springagentops.export.interval", "java.time.Duration"),
                Map.entry("springagentops.export.gzip", "java.lang.Boolean"),
                Map.entry("springagentops.export.batch.max-traces", "java.lang.Integer"),
                Map.entry("springagentops.export.batch.max-spans", "java.lang.Integer"),
                Map.entry("springagentops.export.queue.capacity", "java.lang.Integer"),
                Map.entry("springagentops.export.queue.full-policy",
                        "io.springagentops.sdk.internal.QueueFullPolicy"),
                Map.entry("springagentops.export.retry.max-attempts", "java.lang.Integer"),
                Map.entry("springagentops.export.retry.initial-backoff", "java.time.Duration"),
                Map.entry("springagentops.export.retry.max-backoff", "java.time.Duration"),
                Map.entry("springagentops.export.retry.jitter", "java.lang.Double"),
                Map.entry("springagentops.capture.content", "java.lang.Boolean"),
                Map.entry("springagentops.capture.redaction.fixed-field-names",
                        "java.util.List<java.lang.String>"),
                Map.entry("springagentops.capture.redaction.json-path",
                        "java.util.List<java.lang.String>"),
                Map.entry("springagentops.capture.redaction.header-names",
                        "java.util.List<java.lang.String>"),
                Map.entry("springagentops.capture.redaction.query-parameter-names",
                        "java.util.List<java.lang.String>"),
                Map.entry("springagentops.capture.redaction.regex",
                        "java.util.List<java.lang.String>"));
        Set<String> actualNames = root.path("properties").valueStream()
                .map(node -> node.path("name").asText())
                .collect(Collectors.toSet());

        assertThat(actualNames).containsExactlyInAnyOrderElementsOf(types.keySet());
        types.forEach((name, type) -> {
            JsonNode configured = property(root, name);
            assertThat(configured).as(name).isNotNull();
            assertThat(configured.path("type").asText()).isEqualTo(type);
            assertThat(configured.path("description").asText()).isNotBlank();
        });

        Map<String, Object> defaults = Map.ofEntries(
                Map.entry("springagentops.enabled", false),
                Map.entry("springagentops.service-name", "${spring.application.name}"),
                Map.entry("springagentops.shutdown-timeout", "2s"),
                Map.entry("springagentops.export.interval", "5s"),
                Map.entry("springagentops.export.gzip", true),
                Map.entry("springagentops.export.batch.max-traces", 50),
                Map.entry("springagentops.export.batch.max-spans", 512),
                Map.entry("springagentops.export.queue.capacity", 8192),
                Map.entry("springagentops.export.queue.full-policy", "drop-oldest"),
                Map.entry("springagentops.export.retry.max-attempts", 3),
                Map.entry("springagentops.export.retry.initial-backoff", "500ms"),
                Map.entry("springagentops.export.retry.max-backoff", "5s"),
                Map.entry("springagentops.export.retry.jitter", 0.2),
                Map.entry("springagentops.capture.content", false),
                Map.entry("springagentops.capture.redaction.fixed-field-names",
                        List.of("password", "token", "authorization", "cookie")),
                Map.entry("springagentops.capture.redaction.json-path", List.of()),
                Map.entry("springagentops.capture.redaction.header-names",
                        List.of("authorization", "cookie")),
                Map.entry("springagentops.capture.redaction.query-parameter-names",
                        List.of("api_key", "access_token")),
                Map.entry("springagentops.capture.redaction.regex", List.of()));
        defaults.forEach((name, value) -> assertThat(property(root, name)
                .path("defaultValue")).isEqualTo(JSON.valueToTree(value)));

        assertThat(root.toString()).doesNotContain("project-api-key-canary");
    }

    @Test
    void exposesTheDisabledByDefaultEnableProperty() throws Exception {
        URL metadata = getClass().getClassLoader()
                .getResource("META-INF/spring-configuration-metadata.json");

        assertThat(metadata)
                .as("generated Spring Boot configuration metadata")
                .isNotNull();

        try (InputStream input = metadata.openStream()) {
            JsonNode enabled = property(JSON.readTree(input), "springagentops.enabled");

            assertThat(enabled).as("springagentops.enabled metadata").isNotNull();
            assertThat(enabled.path("type").asText()).isEqualTo("java.lang.Boolean");
            assertThat(enabled.path("defaultValue").asBoolean()).isFalse();
            assertThat(enabled.path("description").asText()).isNotBlank();
        }
    }

    @Test
    void exposesContentCaptureDefaultAndEveryRedactionRuleList() throws Exception {
        URL metadata = getClass().getClassLoader()
                .getResource("META-INF/spring-configuration-metadata.json");

        assertThat(metadata).isNotNull();
        try (InputStream input = metadata.openStream()) {
            JsonNode root = JSON.readTree(input);
            JsonNode content = property(root, "springagentops.capture.content");

            assertThat(content).isNotNull();
            assertThat(content.path("type").asText()).isEqualTo("java.lang.Boolean");
            assertThat(content.path("defaultValue").asBoolean()).isFalse();
            assertThat(content.path("description").asText()).isNotBlank();

            assertDocumentedList(root,
                    "springagentops.capture.redaction.fixed-field-names");
            assertDocumentedList(root, "springagentops.capture.redaction.json-path");
            assertDocumentedList(root, "springagentops.capture.redaction.header-names");
            assertDocumentedList(root,
                    "springagentops.capture.redaction.query-parameter-names");
            assertDocumentedList(root, "springagentops.capture.redaction.regex");
        }
    }

    @Test
    void exposesQueueCapacityAndFullPolicyDefaults() throws Exception {
        URL metadata = getClass().getClassLoader()
                .getResource("META-INF/spring-configuration-metadata.json");

        assertThat(metadata).isNotNull();
        try (InputStream input = metadata.openStream()) {
            JsonNode root = JSON.readTree(input);
            JsonNode capacity = property(
                    root, "springagentops.export.queue.capacity");
            JsonNode policy = property(
                    root, "springagentops.export.queue.full-policy");

            assertThat(capacity).isNotNull();
            assertThat(capacity.path("type").asText()).isEqualTo("java.lang.Integer");
            assertThat(capacity.path("defaultValue").asInt()).isEqualTo(8192);
            assertThat(capacity.path("description").asText()).isNotBlank();

            assertThat(policy).isNotNull();
            assertThat(policy.path("type").asText())
                    .isEqualTo("io.springagentops.sdk.internal.QueueFullPolicy");
            assertThat(policy.path("defaultValue").asText()).isEqualTo("drop-oldest");
            assertThat(policy.path("description").asText()).isNotBlank();

            JsonNode policyHints = hints(
                    root, "springagentops.export.queue.full-policy");
            assertThat(policyHints).isNotNull();
            assertThat(policyHints.path("values").findValuesAsText("value"))
                    .containsExactly("DROP_OLDEST", "DROP_NEWEST");
        }
    }

    private static void assertDocumentedList(JsonNode metadata, String name) {
        JsonNode configured = property(metadata, name);
        assertThat(configured).as(name).isNotNull();
        assertThat(configured.path("type").asText()).isEqualTo("java.util.List<java.lang.String>");
        assertThat(configured.path("description").asText()).isNotBlank();
    }

    private JsonNode metadata() throws Exception {
        URL metadata = getClass().getClassLoader()
                .getResource("META-INF/spring-configuration-metadata.json");
        assertThat(metadata).isNotNull();
        try (InputStream input = metadata.openStream()) {
            return JSON.readTree(input);
        }
    }

    private static JsonNode property(JsonNode metadata, String name) {
        for (JsonNode property : metadata.path("properties")) {
            if (name.equals(property.path("name").asText())) {
                return property;
            }
        }
        return null;
    }

    private static JsonNode hints(JsonNode metadata, String name) {
        for (JsonNode hints : metadata.path("hints")) {
            if (name.equals(hints.path("name").asText())) {
                return hints;
            }
        }
        return null;
    }
}
