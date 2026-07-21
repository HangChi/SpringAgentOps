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

    private static JsonNode property(JsonNode metadata, String name) {
        for (JsonNode property : metadata.path("properties")) {
            if (name.equals(property.path("name").asText())) {
                return property;
            }
        }
        return null;
    }
}
