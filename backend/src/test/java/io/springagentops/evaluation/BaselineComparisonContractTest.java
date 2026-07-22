package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import com.networknt.schema.InputFormat;
import com.networknt.schema.OutputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

final class BaselineComparisonContractTest {
    @Test
    void openApiIsMachineReadableAndExposesBaselineAndComparisonFlows() throws Exception {
        String configuredRoot = System.getProperty("maven.multiModuleProjectDirectory");
        Path root = configuredRoot == null ? Path.of("..").toAbsolutePath().normalize() : Path.of(configuredRoot);
        Path openApi = root.resolve("specs/010-baseline-comparison/contracts/baseline-comparison.openapi.yaml");
        Object document = new Yaml().load(Files.readString(openApi));
        assertThat(document).isInstanceOf(java.util.Map.class);
        assertThat(Files.readString(openApi)).contains("openapi: 3.1.1", "setEvaluationBaseline",
                "getEvaluationBaseline", "createEvaluationComparison", "getEvaluationComparison",
                "Idempotency-Key", "expectedVersion", "DATASET_VERSION_MISMATCH");
    }

    @Test
    void resultSchemaAcceptsExplicitMissingAndRejectsIncompleteMetrics() throws Exception {
        Schema schema;
        try (InputStream input = getClass().getResourceAsStream("/contracts/010/comparison-result.schema.json")) {
            assertThat(input).isNotNull();
            schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(input);
        }
        String metric = "\"baseline\":null,\"candidate\":1,\"absoluteDelta\":null,\"relativeDelta\":null,"
                + "\"baselineSampleCount\":0,\"candidateSampleCount\":1,\"unit\":\"RATIO\","
                + "\"availabilityReason\":\"MEASUREMENT_MISSING\"";
        String metrics = "\"SUCCESS_RATE\":{" + metric + "},\"AVERAGE_SCORE\":{" + metric
                + "},\"AVERAGE_COST_MICROS\":{" + metric + "},\"AVERAGE_LATENCY_MS\":{" + metric
                + "},\"P95_LATENCY_MS\":{" + metric + "},\"TOOL_ERROR_RATE\":{" + metric + "}";
        String payload = "{\"id\":\"00000000-0000-0000-0000-000000000001\",\"projectId\":\"p\","
                + "\"suiteId\":\"00000000-0000-0000-0000-000000000002\",\"channel\":\"main\","
                + "\"baselineRunId\":\"00000000-0000-0000-0000-000000000003\","
                + "\"candidateRunId\":\"00000000-0000-0000-0000-000000000004\","
                + "\"datasetVersionId\":\"00000000-0000-0000-0000-000000000005\","
                + "\"algorithmVersion\":\"1.0.0\",\"result\":{\"algorithmVersion\":\"1.0.0\","
                + "\"metrics\":{" + metrics + "},\"caseChanges\":{\"newFailures\":[],\"fixed\":[],"
                + "\"stillFailed\":[],\"stillPassed\":[],\"incomparable\":[]},\"coverage\":{"
                + "\"unionCases\":0,\"baseline\":{\"total\":0,\"evaluable\":0,\"errors\":0,\"cancelled\":0},"
                + "\"candidate\":{\"total\":0,\"evaluable\":0,\"errors\":0,\"cancelled\":0}}},"
                + "\"digest\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\","
                + "\"createdAt\":\"2026-07-22T12:00:00Z\"}";
        assertThat(schema.validate(payload, InputFormat.JSON, OutputFormat.FLAG).isValid()).isTrue();
        assertThat(schema.validate(payload.replace("\"TOOL_ERROR_RATE\":{" + metric + "}",
                        "\"UNDECLARED_METRIC\":{" + metric + "}"),
                InputFormat.JSON, OutputFormat.FLAG).isValid()).isFalse();
    }
}
