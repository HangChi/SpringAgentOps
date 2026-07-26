package io.springagentops.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.ingestion.ProjectKeyAuthenticator;
import io.springagentops.ingestion.RedactionPolicyPort;
import io.springagentops.ingestion.RedactionPolicyPort.Redacted;
import io.springagentops.trace.query.ProjectAccessAuthorizer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

final class LocalRuntimeConfigurationTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(LocalRuntimeConfiguration.class)
            .withPropertyValues(
                    "springagentops.local.enabled=true",
                    "springagentops.local.api-key=local-test-key",
                    "springagentops.local.project-id=00000000-0000-0000-0000-000000000001");

    @Test
    void localCredentialsAreScopedToTheConfiguredProject() {
        context.run(application -> {
            ProjectKeyAuthenticator keys = application.getBean(ProjectKeyAuthenticator.class);
            ProjectAccessAuthorizer reads = application.getBean(ProjectAccessAuthorizer.class);

            assertThat(keys.authenticate("wrong-key")).isEmpty();
            assertThat(keys.authenticate("local-test-key"))
                    .get()
                    .extracting(ProjectKeyAuthenticator.AuthenticatedProject::projectId)
                    .isEqualTo("00000000-0000-0000-0000-000000000001");
            assertThat(reads.canRead(null, "00000000-0000-0000-0000-000000000001"))
                    .isTrue();
            assertThat(reads.canRead(null, "another-project")).isFalse();
        });
    }

    @Test
    void localIngestionStillRemovesCapturedModelContentByDefault() {
        context.run(application -> {
            RedactionPolicyPort policy = application.getBean(RedactionPolicyPort.class);
            ObjectMapper json = new ObjectMapper();
            Redacted result = (Redacted) policy.redact(
                    "00000000-0000-0000-0000-000000000001",
                    json.readTree("""
                            {
                              "spans": [{
                                "input": {"state": "CAPTURED", "text": "private prompt"},
                                "output": {"state": "CAPTURED", "text": "private answer"}
                              }]
                            }
                            """));

            assertThat(result.trace().at("/spans/0/input/state").asText())
                    .isEqualTo("NOT_CAPTURED");
            assertThat(result.trace().at("/spans/0/input").size()).isEqualTo(1);
            assertThat(result.trace().at("/spans/0/output/state").asText())
                    .isEqualTo("NOT_CAPTURED");
            assertThat(result.trace().at("/spans/0/output").size()).isEqualTo(1);
        });
    }
}
