package io.springagentops.starter.acceptance;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class SpringAiCompatibilityAcceptanceIT {

    @Test
    void supportedSpringAiPatchesBuildAndPassTheFullTestSuite() throws Exception {
        List<String> versions = manifestVersions();

        assertThat(versions).containsExactly("1.1.0", "1.1.7");
        assertThat(MavenWrapperMatrix.fromRepositoryRoot().run(versions))
                .allSatisfy(result -> {
                    assertThat(result.timedOut())
                            .as("Spring AI %s timed out%n%s", result.version(), result.output())
                            .isFalse();
                    assertThat(result.exitCode())
                            .as("Spring AI %s failed%n%s", result.version(), result.output())
                            .isZero();
                });
    }

    private static List<String> manifestVersions() throws Exception {
        try (InputStream input = SpringAiCompatibilityAcceptanceIT.class
                .getResourceAsStream("/contracts/002/compatibility-matrix.json")) {
            assertThat(input).as("compatibility matrix test resource").isNotNull();
            JsonNode manifest = new ObjectMapper().readTree(input);
            List<String> versions = new ArrayList<>();
            manifest.at("/springAi/ci").forEach(node -> versions.add(node.asText()));
            return List.copyOf(versions);
        }
    }
}
