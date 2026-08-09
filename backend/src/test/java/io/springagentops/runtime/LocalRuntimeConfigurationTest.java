package io.springagentops.runtime;

import io.springagentops.ingestion.ProjectKeyAuthenticator;
import io.springagentops.ingestion.RedactionPolicyPort;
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
            assertThat(keys.authenticate("wrong-key")).isEmpty();
            assertThat(keys.authenticate("local-test-key"))
                    .get()
                    .extracting(ProjectKeyAuthenticator.AuthenticatedProject::projectId)
                    .isEqualTo("00000000-0000-0000-0000-000000000001");
        });
    }

    @Test
    void localRuntimeDefersCapturePolicyToTheSecurityControlPlane() {
        context.run(application -> {
            assertThat(application.getBeansOfType(RedactionPolicyPort.class)).isEmpty();
        });
    }
}
