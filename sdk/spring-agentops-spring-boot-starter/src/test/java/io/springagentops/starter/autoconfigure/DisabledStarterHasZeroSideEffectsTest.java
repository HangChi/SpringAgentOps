package io.springagentops.starter.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

final class DisabledStarterHasZeroSideEffectsTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SpringAgentOpsAutoConfiguration.class));

    @Test
    void doesNotLoadAutoConfigurationWhenTheEnablePropertyIsAbsent() {
        contextRunner.run(context ->
                org.assertj.core.api.Assertions.assertThat(context)
                        .doesNotHaveBean(SpringAgentOpsAutoConfiguration.class));
    }
}
