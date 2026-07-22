package io.springagentops.dataset;

import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import static org.assertj.core.api.Assertions.assertThat;

final class DatasetContractTest {

    @Test
    void openApiAndJsonSchemaAreMachineReadableAndExposeCoreFlows() throws Exception {
        String configuredRoot = System.getProperty("maven.multiModuleProjectDirectory");
        Path root = configuredRoot == null ? Path.of("..").toAbsolutePath().normalize()
                : Path.of(configuredRoot);
        Path openApi = root.resolve("specs/007-dataset-management/contracts/dataset.openapi.yaml");
        Path schema = root.resolve("specs/007-dataset-management/contracts/test-case.schema.json");

        Object document = new Yaml().load(Files.readString(openApi));
        JsonNode caseSchema = new ObjectMapper().readTree(Files.readString(schema));

        assertThat(document).isInstanceOf(java.util.Map.class);
        String api = Files.readString(openApi);
        assertThat(api).contains("openapi: 3.1.1", "/datasets:", "/versions/import:",
                "/publish:", "/export:", "application/x-ndjson");
        assertThat(caseSchema.path("additionalProperties").asBoolean()).isFalse();
        assertThat(caseSchema.path("required")).extracting(JsonNode::asText)
                .containsExactly("name", "input");
    }
}
