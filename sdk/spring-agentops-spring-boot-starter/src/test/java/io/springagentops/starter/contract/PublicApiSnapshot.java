package io.springagentops.starter.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

record PublicApiSnapshot(String autoConfigurationClass) {

    private static final ObjectMapper JSON = new ObjectMapper();

    static PublicApiSnapshot load(String resource) {
        try (InputStream input = PublicApiSnapshot.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing public API snapshot: " + resource);
            }
            JsonNode root = JSON.readTree(input);
            String autoConfigurationClass = root.path("autoConfigurationClass").textValue();
            if (autoConfigurationClass == null || autoConfigurationClass.isBlank()) {
                throw new IllegalArgumentException(
                        "Public API snapshot is missing autoConfigurationClass");
            }
            return new PublicApiSnapshot(autoConfigurationClass);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read public API snapshot: " + resource, exception);
        }
    }
}
