package io.springagentops.starter.contract;

import java.io.InputStream;
import java.net.URL;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class ConfigurationMetadataTest {

    private static final ObjectMapper JSON = new ObjectMapper();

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
