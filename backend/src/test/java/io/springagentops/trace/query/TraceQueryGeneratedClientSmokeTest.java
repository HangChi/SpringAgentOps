package io.springagentops.trace.query;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class TraceQueryGeneratedClientSmokeTest {

    @Test
    void generatedJavaClientContainsEveryQueryOperation() throws Exception {
        Path api = Path.of("target", "generated-test-sources", "trace-query-client",
                "src", "main", "java", "io", "springagentops", "generated",
                "tracequery", "api", "DefaultApi.java");

        assertThat(api).exists();
        assertThat(Files.readString(api))
                .contains("listTraces(", "getTraceDetail(", "getSpanContent(");
    }
}
