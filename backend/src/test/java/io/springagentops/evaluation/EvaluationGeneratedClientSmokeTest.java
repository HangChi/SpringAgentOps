package io.springagentops.evaluation;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class EvaluationGeneratedClientSmokeTest {
    @Test
    void generatedClientContainsEveryEvaluationOperation() throws Exception {
        Path api = Path.of("target", "generated-test-sources", "evaluation-runner-client",
                "src", "main", "java", "io", "springagentops", "generated",
                "evaluation", "api", "DefaultApi.java");
        assertThat(api).exists();
        assertThat(Files.readString(api)).contains(
                "createEvaluationSuite(", "listEvaluationSuites(", "getEvaluationSuite(",
                "updateEvaluationSuite(", "createEvaluationRun(", "listEvaluationRuns(",
                "getEvaluationRun(", "listEvaluationCaseResults(", "cancelEvaluationRun(");
    }
}
