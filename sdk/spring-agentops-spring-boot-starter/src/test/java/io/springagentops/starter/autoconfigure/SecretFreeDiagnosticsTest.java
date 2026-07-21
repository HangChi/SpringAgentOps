package io.springagentops.starter.autoconfigure;

import java.util.Arrays;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.springagentops.sdk.TraceTransport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

final class SecretFreeDiagnosticsTest {

    private static final String API_KEY = "project-api-key-canary-123456";

    @Test
    void enabledContextBeansAndMetersDoNotRenderTheApiKey() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();

        runner().withBean(MeterRegistry.class, () -> meters)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    String beanStrings = Arrays.stream(
                                    context.getBeanDefinitionNames())
                            .map(context::getBean)
                            .map(String::valueOf)
                            .reduce("", (left, right) -> left + '\n' + right);
                    assertThat(beanStrings).doesNotContain(API_KEY);
                    assertThat(context.getBean(TraceTransport.class).toString())
                            .doesNotContain(API_KEY);
                    assertThat(meters.getMeters().toString()).doesNotContain(API_KEY);
                });
    }

    @Test
    void invalidApiKeyFailureDoesNotRenderTheRejectedValue() {
        String rejected = API_KEY.repeat(30);

        runner().withPropertyValues("springagentops.api-key=" + rejected)
                .run(context -> assertThat(failureChain(context.getStartupFailure()))
                        .contains("ST_CONFIG_RANGE: springagentops.api-key")
                        .doesNotContain(rejected));
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        SpringAgentOpsAutoConfiguration.class))
                .withPropertyValues(
                        "springagentops.enabled=true",
                        "springagentops.endpoint=https://collector.example/ingestion",
                        "springagentops.api-key=" + API_KEY,
                        "springagentops.environment=test",
                        "springagentops.service-name=checkout");
    }

    private static String failureChain(Throwable failure) {
        StringBuilder value = new StringBuilder();
        for (Throwable current = failure; current != null; current = current.getCause()) {
            value.append(current.getClass().getName())
                    .append(':')
                    .append(current.getMessage())
                    .append('\n');
        }
        return value.toString();
    }
}
