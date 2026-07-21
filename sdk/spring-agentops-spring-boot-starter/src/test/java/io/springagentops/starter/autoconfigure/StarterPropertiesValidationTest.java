package io.springagentops.starter.autoconfigure;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

final class StarterPropertiesValidationTest {

    private static final String API_KEY = "valid-api-key-123456";

    @Test
    void enabledStarterRequiresEndpointApiKeyEnvironmentAndServiceName() {
        assertFailure(
                "ST_CONFIG_REQUIRED: springagentops.endpoint",
                "springagentops.endpoint=",
                "springagentops.api-key=" + API_KEY,
                "springagentops.environment=test",
                "springagentops.service-name=checkout");
        assertFailure(
                "ST_CONFIG_REQUIRED: springagentops.api-key",
                "springagentops.endpoint=https://collector.example/ingestion",
                "springagentops.api-key=",
                "springagentops.environment=test",
                "springagentops.service-name=checkout");
        assertFailure(
                "ST_CONFIG_REQUIRED: springagentops.environment",
                "springagentops.endpoint=https://collector.example/ingestion",
                "springagentops.api-key=" + API_KEY,
                "springagentops.environment=",
                "springagentops.service-name=checkout");
        assertFailure(
                "ST_CONFIG_REQUIRED: springagentops.service-name",
                "springagentops.endpoint=https://collector.example/ingestion",
                "springagentops.api-key=" + API_KEY,
                "springagentops.environment=test",
                "springagentops.service-name=",
                "spring.application.name=");
    }

    @Test
    void serviceNameFallsBackToSpringApplicationName() {
        baseRunner()
                .withPropertyValues(
                        "springagentops.service-name=",
                        "spring.application.name=checkout-from-application")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var validated = context.getBean(
                            StarterConfigurationValidator.ValidatedConfiguration.class);
                    assertThat(validated.serviceName())
                            .isEqualTo("checkout-from-application");
                });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRanges")
    void rejectsOutOfRangeValuesWithoutEchoingThem(
            String property, String value) {
        baseRunner().withPropertyValues(property + "=" + value)
                .run(context -> assertSafeFailure(
                        context.getStartupFailure(),
                        "ST_CONFIG_RANGE: " + property,
                        value));
    }

    @Test
    void productionRejectsRemoteHttpButAllowsLoopbackHttp() {
        baseRunner().withPropertyValues(
                        "springagentops.environment=production",
                        "springagentops.endpoint=http://collector.example/ingestion")
                .run(context -> assertSafeFailure(
                        context.getStartupFailure(),
                        "ST_CONFIG_ENDPOINT: springagentops.endpoint",
                        "http://collector.example/ingestion"));

        baseRunner().withPropertyValues(
                        "springagentops.environment=PRODUCTION",
                        "springagentops.endpoint=http://127.0.0.1:4318/ingestion")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void nonProductionMayUseRemoteHttp() {
        baseRunner().withPropertyValues(
                        "springagentops.environment=development",
                        "springagentops.endpoint=http://collector.example/ingestion")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void rejectsEndpointUserInfoUnsupportedSchemesAndMalformedUris() {
        assertEndpointFailure("https://user:password@collector.example/ingestion");
        assertEndpointFailure("ftp://collector.example/ingestion");
        assertEndpointFailure("not a uri");
    }

    private static Stream<Arguments> invalidRanges() {
        return Stream.of(
                Arguments.of("springagentops.api-key", "short"),
                Arguments.of("springagentops.environment", "e".repeat(256)),
                Arguments.of("springagentops.service-name", "s".repeat(256)),
                Arguments.of("springagentops.export.interval", "99ms"),
                Arguments.of("springagentops.export.interval", "11m"),
                Arguments.of("springagentops.export.batch.max-traces", "0"),
                Arguments.of("springagentops.export.batch.max-traces", "101"),
                Arguments.of("springagentops.export.batch.max-spans", "0"),
                Arguments.of("springagentops.export.batch.max-spans", "5001"),
                Arguments.of("springagentops.export.queue.capacity", "0"),
                Arguments.of("springagentops.export.queue.capacity", "1000001"),
                Arguments.of("springagentops.export.retry.max-attempts", "0"),
                Arguments.of("springagentops.export.retry.max-attempts", "11"),
                Arguments.of("springagentops.export.retry.initial-backoff", "9ms"),
                Arguments.of("springagentops.export.retry.initial-backoff", "61s"),
                Arguments.of("springagentops.export.retry.max-backoff", "5ms"),
                Arguments.of("springagentops.export.retry.max-backoff", "301s"),
                Arguments.of("springagentops.export.retry.jitter", "-0.1"),
                Arguments.of("springagentops.export.retry.jitter", "1.1"),
                Arguments.of("springagentops.shutdown-timeout", "-1s"),
                Arguments.of("springagentops.shutdown-timeout", "31s"));
    }

    private void assertEndpointFailure(String endpoint) {
        baseRunner().withPropertyValues("springagentops.endpoint=" + endpoint)
                .run(context -> assertSafeFailure(
                        context.getStartupFailure(),
                        "ST_CONFIG_ENDPOINT: springagentops.endpoint",
                        endpoint));
    }

    private void assertFailure(String expectedMessage, String... properties) {
        runner().withPropertyValues(properties)
                .run(context -> assertSafeFailure(
                        context.getStartupFailure(), expectedMessage, API_KEY));
    }

    private ApplicationContextRunner baseRunner() {
        return runner().withPropertyValues(
                "springagentops.endpoint=https://collector.example/ingestion",
                "springagentops.api-key=" + API_KEY,
                "springagentops.environment=test",
                "springagentops.service-name=checkout");
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        SpringAgentOpsAutoConfiguration.class))
                .withPropertyValues("springagentops.enabled=true");
    }

    private static void assertSafeFailure(
            Throwable startupFailure,
            String expectedMessage,
            String forbiddenValue) {
        Throwable failure = rootCause(startupFailure);
        assertThat(failure)
                .isInstanceOf(StarterConfigurationException.class)
                .hasMessage(expectedMessage);
        assertThat(failureChain(startupFailure)).doesNotContain(forbiddenValue);
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable current = failure;
        while (current != null && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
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
