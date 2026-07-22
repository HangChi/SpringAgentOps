package io.springagentops.evaluation;

import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import static org.assertj.core.api.Assertions.assertThat;

final class EvaluationContractTest {
    @Test
    void openApiAndRunSchemaAreMachineReadableAndExposeDurableFlows() throws Exception {
        String configuredRoot = System.getProperty("maven.multiModuleProjectDirectory");
        Path root = configuredRoot == null ? Path.of("..").toAbsolutePath().normalize() : Path.of(configuredRoot);
        Path openApi = root.resolve("specs/008-evaluation-runner/contracts/evaluation-runner.openapi.yaml");
        Path schema = root.resolve("specs/008-evaluation-runner/contracts/evaluation-run.schema.json");

        Object document = new Yaml().load(Files.readString(openApi));
        JsonNode run = new ObjectMapper().readTree(Files.readString(schema));

        assertThat(document).isInstanceOf(java.util.Map.class);
        assertThat(Files.readString(openApi)).contains("openapi: 3.1.1", "Idempotency-Key",
                "/evaluation-suites:", "/evaluation-runs:", "{runId}:cancel:",
                "PENDING", "RUNNING", "COMPLETED", "FAILED", "CANCELLED");
        assertThat(run.path("additionalProperties").asBoolean()).isFalse();
        assertThat(run.at("/properties/progress/required")).extracting(JsonNode::asText)
                .containsExactly("total", "pending", "running", "passed", "failed", "error", "cancelled");
    }
}
