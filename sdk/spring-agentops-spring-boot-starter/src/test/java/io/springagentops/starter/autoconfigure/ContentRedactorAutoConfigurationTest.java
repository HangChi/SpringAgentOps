package io.springagentops.starter.autoconfigure;

import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.internal.RedactionConfigurationException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

final class ContentRedactorAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SpringAgentOpsAutoConfiguration.class))
            .withPropertyValues(
                    "springagentops.enabled=true",
                    "springagentops.endpoint=https://collector.example/ingestion",
                    "springagentops.api-key=valid-api-key-123456",
                    "springagentops.environment=test",
                    "springagentops.service-name=checkout");

    @Test
    void enabledStarterCreatesOneDefaultContentRedactor() {
        runner.run(context -> assertThat(context).hasSingleBean(ContentRedactor.class));
    }

    @Test
    void customContentRedactorMakesTheDefaultBackOff() {
        ContentRedactor custom = candidate -> new RedactionResult.NotCaptured(
                RedactionResult.Reason.DISABLED);

        runner.withBean(ContentRedactor.class, () -> custom)
                .run(context -> assertThat(context.getBean(ContentRedactor.class))
                        .isSameAs(custom));
    }

    @Test
    void invalidRuleFailsStartupWithoutEchoingTheRule() {
        String unsafeRule = "(secret+)+";

        runner.withPropertyValues(
                        "springagentops.capture.redaction.regex[0]=" + unsafeRule)
                .run(context -> {
                    Throwable failure = rootCause(context.getStartupFailure());
                    assertThat(failure)
                            .isInstanceOf(RedactionConfigurationException.class)
                            .hasMessageContaining(
                                    "ST_CONFIG_REDACTION_RULE",
                                    "springagentops.capture.redaction.regex")
                            .hasMessageNotContaining(unsafeRule);
                });
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable current = failure;
        while (current != null && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}
