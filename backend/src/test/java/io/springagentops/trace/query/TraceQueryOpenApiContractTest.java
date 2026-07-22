package io.springagentops.trace.query;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import static org.assertj.core.api.Assertions.assertThat;

final class TraceQueryOpenApiContractTest {

    @Test
    @SuppressWarnings("unchecked")
    void openApi31DefinesAllOperationsAndClosedCoreSchemas() {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(
                "contracts/005/trace-query.openapi.yaml")) {
            assertThat(input).as("005 OpenAPI contract").isNotNull();
            Map<String, Object> contract = new Yaml().load(input);

            assertThat(contract.get("openapi")).isEqualTo("3.1.1");
            Map<String, Object> paths = map(contract.get("paths"));
            assertThat(paths).containsOnlyKeys(
                    "/api/v1/projects/{projectId}/traces",
                    "/api/v1/projects/{projectId}/traces/{traceId}",
                    "/api/v1/projects/{projectId}/traces/{traceId}/spans/{spanId}/contents/{slot}");
            Map<String, Object> schemas = map(map(contract.get("components")).get("schemas"));
            assertThat(schemas).containsKeys(
                    "TraceListResponse", "TraceDetail", "ContentResponse", "Problem");
            assertThat(map(schemas.get("TraceListResponse")).get("additionalProperties")).isEqualTo(false);
            assertThat(map(schemas.get("TraceDetail")).get("additionalProperties")).isEqualTo(false);
            assertThat(map(schemas.get("ContentResponse")).get("additionalProperties")).isEqualTo(false);
            Map<String, Object> state = map(schemas.get("ContentState"));
            assertThat((List<Object>) state.get("enum"))
                    .containsExactly("NOT_CAPTURED", "CAPTURED_EMPTY", "AVAILABLE", "EXPIRED", "DELETED");
            Map<String, Object> listOperation = map(
                    map(paths.get("/api/v1/projects/{projectId}/traces")).get("get"));
            Map<String, Object> detailOperation = map(
                    map(paths.get("/api/v1/projects/{projectId}/traces/{traceId}")).get("get"));
            assertThat(map(listOperation.get("responses"))).containsKey("503");
            assertThat(map(detailOperation.get("responses"))).containsKey("503");
        }
        catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }
}
