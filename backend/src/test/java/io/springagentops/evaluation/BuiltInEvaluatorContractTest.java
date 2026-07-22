package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;

import org.junit.jupiter.api.Test;

import com.networknt.schema.InputFormat;
import com.networknt.schema.OutputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

class BuiltInEvaluatorContractTest {
    @Test
    void definitionAndResultSchemasValidateCanonicalPayloads() throws Exception {
        Schema definition = schema("/contracts/009/evaluator-definition.schema.json");
        Schema result = schema("/contracts/009/evaluator-result.schema.json");

        assertThat(valid(definition, """
                {"id":"latency","type":"MAX_LATENCY","version":"1.0.0","enabled":true,
                 "config":{"maximumMs":250}}
                """)).isTrue();
        assertThat(valid(definition, """
                {"id":"unsafe","type":"SCRIPT","version":"1.0.0","enabled":true,"config":{}}
                """)).isFalse();
        assertThat(valid(result, """
                {"definitionId":"latency","status":"PASS","score":1,"reasonCode":"EV_MAX_LATENCY_WITHIN_LIMIT",
                 "details":{"actualMs":10,"maximumMs":250},"evaluatorType":"MAX_LATENCY",
                 "evaluatorVersion":"1.0.0","configDigest":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}
                """)).isTrue();
        assertThat(valid(result, """
                {"definitionId":"latency","status":"ERROR","score":1,"reasonCode":"EV_MAX_LATENCY_MEASUREMENT_MISSING",
                 "details":{},"evaluatorType":"MAX_LATENCY","evaluatorVersion":"1.0.0",
                 "configDigest":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}
                """)).isFalse();
    }

    private static Schema schema(String resource) throws Exception {
        try (InputStream input = BuiltInEvaluatorContractTest.class.getResourceAsStream(resource)) {
            assertThat(input).as(resource).isNotNull();
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(input);
        }
    }

    private static boolean valid(Schema schema, String json) {
        return schema.validate(json, InputFormat.JSON, OutputFormat.FLAG).isValid();
    }
}
