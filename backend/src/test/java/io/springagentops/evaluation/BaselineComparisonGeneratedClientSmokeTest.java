package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class BaselineComparisonGeneratedClientSmokeTest {
    @Test
    void generatedClientContainsAllComparisonOperations() throws Exception {
        Path api = Path.of("target", "generated-test-sources", "baseline-comparison-client", "src", "main",
                "java", "io", "springagentops", "generated", "comparison", "api", "DefaultApi.java");
        assertThat(api).exists();
        assertThat(Files.readString(api)).contains("setEvaluationBaseline(", "getEvaluationBaseline(",
                "createEvaluationComparison(", "getEvaluationComparison(");
    }
}
