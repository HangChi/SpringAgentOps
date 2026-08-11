package io.springagentops.security;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.dataset.DatasetConfiguration.DefaultDenyingDatasetProjectAuthorizer;
import io.springagentops.dataset.DatasetProjectAuthorizer;
import io.springagentops.evaluation.EvaluationConfiguration.DefaultDenyingEvaluationProjectAuthorizer;
import io.springagentops.evaluation.EvaluationProjectAuthorizer;
import io.springagentops.github.GitHubAppConfiguration.DefaultDenyingGitHubProjectAuthorizer;
import io.springagentops.github.GitHubProjectAuthorizer;
import io.springagentops.ingestion.RedactionPolicyPort;
import io.springagentops.trace.query.ProjectAccessAuthorizer;
import io.springagentops.trace.query.TraceQueryConfiguration.DefaultDenyingProjectAccessAuthorizer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

final class SecurityModuleConfigurationTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JdbcTemplateAutoConfiguration.class))
            .withBean(DataSource.class, () -> mock(DataSource.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(SecurityProperties.class, SecurityProperties::new)
            .withBean(DefaultDenyingProjectAccessAuthorizer.class,
                    DefaultDenyingProjectAccessAuthorizer::new)
            .withBean(DefaultDenyingDatasetProjectAuthorizer.class,
                    DefaultDenyingDatasetProjectAuthorizer::new)
            .withBean(DefaultDenyingEvaluationProjectAuthorizer.class,
                    DefaultDenyingEvaluationProjectAuthorizer::new)
            .withBean(DefaultDenyingGitHubProjectAuthorizer.class,
                    DefaultDenyingGitHubProjectAuthorizer::new)
            .withUserConfiguration(SecurityModuleConfiguration.class);

    @Test
    void autoConfiguredJdbcTemplateEnablesTheCapturePolicyBoundary() {
        context.run(application -> {
            assertThat(application).hasSingleBean(JdbcTemplate.class);
            assertThat(application).hasSingleBean(RedactionPolicyPort.class);
        });
    }

    @Test
    void productionAuthorizersOverrideFailClosedModuleFallbacks() {
        context.run(application -> {
            assertThat(application.getBean(ProjectAccessAuthorizer.class))
                    .isInstanceOf(TraceQuerySecurityAuthorizer.class);
            assertThat(application.getBean(DatasetProjectAuthorizer.class))
                    .isInstanceOf(DatasetSecurityAuthorizer.class);
            assertThat(application.getBean(EvaluationProjectAuthorizer.class))
                    .isInstanceOf(EvaluationSecurityAuthorizer.class);
            assertThat(application.getBean(GitHubProjectAuthorizer.class))
                    .isInstanceOf(GitHubSecurityAuthorizer.class);
        });
    }
}
