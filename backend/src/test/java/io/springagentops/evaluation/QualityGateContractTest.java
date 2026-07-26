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

final class QualityGateContractTest {
    @Test
    void openApiIsMachineReadableAndExposesVersionedGateFlows() throws Exception {
        Path openApi = root().resolve("specs/011-quality-gate/contracts/quality-gate.openapi.yaml");
        Object document = new Yaml().load(Files.readString(openApi));

        assertThat(document).isInstanceOf(java.util.Map.class);
        assertThat(Files.readString(openApi)).contains("openapi: 3.1.1",
                "createQualityGate", "getQualityGate", "updateQualityGate",
                "getQualityGateVersion", "activateQualityGateVersion",
                "evaluateQualityGate", "getQualityGateEvaluation",
                "PROJECT_SCOPE_MISMATCH", "GATE_VERSION_CONFLICT");
    }

    @Test
    void gateVersionSchemaAcceptsSixClosedRuleShapesAndRejectsScripts() throws Exception {
        Schema schema = schema("/contracts/011/gate-version.schema.json");
        String rules = """
                [
                  {"id":"success","type":"SUCCESS_RATE_MAX_DROP_PERCENT","threshold":2,
                   "missingPolicy":"NOT_EVALUATED","minCoverage":0.9},
                  {"id":"score","type":"AVERAGE_SCORE_MINIMUM","threshold":0.8,
                   "missingPolicy":"NOT_EVALUATED"},
                  {"id":"cost","type":"AVERAGE_COST_MAX_INCREASE_PERCENT","threshold":5,
                   "missingPolicy":"NOT_EVALUATED","minCoverage":0.9},
                  {"id":"latency","type":"P95_LATENCY_MAX_INCREASE_PERCENT","threshold":10,
                   "missingPolicy":"NOT_EVALUATED","minCoverage":0.9},
                  {"id":"security","type":"SECURITY_EVALUATOR_ZERO_FAILURES",
                   "missingPolicy":"FAIL","evaluatorSelector":{"type":"security"}},
                  {"id":"core","type":"CORE_CASES_MUST_PASS","missingPolicy":"FAIL",
                   "caseIds":["login","checkout"]}
                ]
                """;
        String payload = "{\"id\":\"00000000-0000-0000-0000-000000000011\","
                + "\"gateId\":\"00000000-0000-0000-0000-000000000012\","
                + "\"projectId\":\"project-alpha\",\"name\":\"release\",\"version\":1,"
                + "\"enabled\":true,\"rules\":" + rules + ",\"createdAt\":\"2026-07-26T02:00:00Z\"}";

        assertThat(schema.validate(payload, InputFormat.JSON, OutputFormat.FLAG).isValid()).isTrue();
        assertThat(schema.validate(payload.replace("\"SUCCESS_RATE_MAX_DROP_PERCENT\"",
                        "\"USER_SCRIPT\""), InputFormat.JSON, OutputFormat.FLAG).isValid()).isFalse();
    }

    @Test
    void resultSchemaRequiresExplainableMissingValuesAndStableDigests() throws Exception {
        Schema schema = schema("/contracts/011/gate-result.schema.json");
        String payload = """
                {
                  "id":"00000000-0000-0000-0000-000000000021",
                  "projectId":"project-alpha",
                  "gateId":"00000000-0000-0000-0000-000000000012",
                  "gateVersionId":"00000000-0000-0000-0000-000000000011",
                  "gateVersion":1,
                  "comparisonId":"00000000-0000-0000-0000-000000000022",
                  "comparisonDigest":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                  "status":"NOT_EVALUATED",
                  "ruleResults":[{
                    "ruleId":"cost","type":"AVERAGE_COST_MAX_INCREASE_PERCENT",
                    "status":"NOT_EVALUATED","threshold":5,"actual":null,
                    "reasonCode":"METRIC_UNAVAILABLE"
                  }],
                  "evaluatedAt":"2026-07-26T02:00:00Z",
                  "resultDigest":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
                }
                """;

        assertThat(schema.validate(payload, InputFormat.JSON, OutputFormat.FLAG).isValid()).isTrue();
        assertThat(schema.validate(payload.replace("\"actual\":null,", ""),
                InputFormat.JSON, OutputFormat.FLAG).isValid()).isFalse();
    }

    @Test
    void eventContractContainsOnlySafeSummaryFields() throws Exception {
        Schema schema = schema("/contracts/011/quality-gate-event.schema.json");
        String payload = """
                {
                  "eventType":"quality-gate.evaluated.v1",
                  "evaluationId":"00000000-0000-0000-0000-000000000021",
                  "projectId":"project-alpha",
                  "gateId":"00000000-0000-0000-0000-000000000012",
                  "gateVersionId":"00000000-0000-0000-0000-000000000011",
                  "comparisonId":"00000000-0000-0000-0000-000000000022",
                  "status":"FAILED",
                  "failedRuleIds":["core","security"],
                  "resultDigest":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                  "occurredAt":"2026-07-26T02:00:00Z"
                }
                """;

        assertThat(schema.validate(payload, InputFormat.JSON, OutputFormat.FLAG).isValid()).isTrue();
        assertThat(schema.validate(payload.replace("\"status\":\"FAILED\",",
                        "\"status\":\"FAILED\",\"actual\":0,"),
                InputFormat.JSON, OutputFormat.FLAG).isValid()).isFalse();
    }

    private Schema schema(String resource) throws Exception {
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertThat(input).isNotNull();
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(input);
        }
    }

    private static Path root() {
        String configured = System.getProperty("maven.multiModuleProjectDirectory");
        return configured == null ? Path.of("..").toAbsolutePath().normalize() : Path.of(configured);
    }
}
