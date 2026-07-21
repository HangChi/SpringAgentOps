package io.springagentops.springai.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

import static org.assertj.core.api.Assertions.assertThat;

final class TraceSchemaAssertions {

    private static final String SCHEMA_RESOURCE = "contracts/001/trace.schema.json";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Schema SCHEMA = loadSchema();

    private TraceSchemaAssertions() {
    }

    static JsonNode assertValid(byte[] payload) {
        var violations = SCHEMA.validate(
                new String(payload, java.nio.charset.StandardCharsets.UTF_8),
                InputFormat.JSON,
                executionContext -> executionContext.executionConfig(
                        config -> config.formatAssertionsEnabled(true)));
        assertThat(violations).as("001 TraceBatch schema violations").isEmpty();
        try {
            return JSON.readTree(payload);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot parse serialized TraceBatch", exception);
        }
    }

    private static Schema loadSchema() {
        try (InputStream input = TraceSchemaAssertions.class.getClassLoader()
                .getResourceAsStream(SCHEMA_RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing contract resource: " + SCHEMA_RESOURCE);
            }
            JsonNode schema = JSON.readTree(input);
            return SchemaRegistry
                    .withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(schema.toString(), InputFormat.JSON);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read TraceBatch schema", exception);
        }
    }
}
