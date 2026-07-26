package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class QualityGateGeneratedClientSmokeTest {
    @Test
    void generatedClientContainsAllQualityGateOperations() throws Exception {
        Path api = Path.of("target", "generated-test-sources", "quality-gate-client", "src", "main",
                "java", "io", "springagentops", "generated", "qualitygate", "api", "DefaultApi.java");
        assertThat(api).exists();
        assertThat(Files.readString(api)).contains("createQualityGate(", "getQualityGate(",
                "updateQualityGate(", "getQualityGateVersion(", "activateQualityGateVersion(",
                "evaluateQualityGate(", "getQualityGateEvaluation(");
    }
}
