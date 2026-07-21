package io.springagentops.sdk.contract;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import io.springagentops.sdk.ContentCandidate;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.internal.DefaultContentRedactor;
import io.springagentops.sdk.internal.RedactionConfigurationException;
import io.springagentops.sdk.internal.RedactionRules;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;

final class ContentRedactionLimitsTest {

    @Test
    void configuredRuleLimitsFailWithSafeMetadata() {
        List<String> tooMany = new ArrayList<>();
        for (int index = 0; index < 129; index++) {
            tooMany.add("field-" + index);
        }
        assertSafeConfigurationFailure(
                () -> new DefaultContentRedactor(new RedactionRules(
                        tooMany, List.of(), List.of(), List.of(), List.of())),
                "springagentops.capture.redaction.fixed-field-names",
                "field-128");
        assertSafeConfigurationFailure(
                () -> new DefaultContentRedactor(new RedactionRules(
                        List.of("x".repeat(1_025)),
                        List.of(), List.of(), List.of(), List.of())),
                "springagentops.capture.redaction.fixed-field-names",
                "xxxxxxxx");
        assertSafeConfigurationFailure(
                () -> new DefaultContentRedactor(new RedactionRules(
                        List.of(), List.of("$.users["), List.of(), List.of(), List.of())),
                "springagentops.capture.redaction.json-path",
                "$.users[");
    }

    @Test
    void unsafeRegexConstructsFailAtCompilationWithoutEchoingTheRule() {
        for (String unsafe : List.of("(a+)+", "(?=secret)", "(secret)\\1")) {
            assertSafeConfigurationFailure(
                    () -> new DefaultContentRedactor(new RedactionRules(
                            List.of(), List.of(), List.of(), List.of(), List.of(unsafe))),
                    "springagentops.capture.redaction.regex",
                    unsafe);
        }
    }

    @Test
    void leadingInlineRegexFlagsRemainCompatibleWithTheQuickstart() {
        DefaultContentRedactor redactor = new DefaultContentRedactor(new RedactionRules(
                List.of(), List.of(), List.of(), List.of(),
                List.of("(?i)bearer\\s+[a-z0-9._-]+")));

        RedactionResult result = redactor.redact(new ContentCandidate(
                ContentCandidate.Source.MODEL_INPUT,
                ContentCandidate.Format.TEXT,
                "text/plain",
                "BEARER quickstart-secret"));

        assertThat(result).isEqualTo(new RedactionResult.Captured(
                "text/plain", "[REDACTED]"));
    }

    @Test
    void jsonNestingBeyondSixtyFourFailsClosed() {
        String secret = "deep-secret";
        String value = "{\"level\":".repeat(65) + "\"" + secret + "\"" + "}".repeat(65);
        DefaultContentRedactor redactor = new DefaultContentRedactor(new RedactionRules(
                List.of("password"), List.of(), List.of(), List.of(), List.of()));

        RedactionResult result = redactor.redact(new ContentCandidate(
                ContentCandidate.Source.TOOL_ARGUMENTS,
                ContentCandidate.Format.JSON,
                "application/json",
                value));

        assertThat(result).isEqualTo(new RedactionResult.NotCaptured(
                RedactionResult.Reason.LIMIT_EXCEEDED));
        assertThat(result.toString()).doesNotContain(secret);
    }

    @Test
    void precompiledRulesHandleNearLimitInputWithinTheSmokeBudget() {
        String value = "Bearer " + "a".repeat(60_000);
        DefaultContentRedactor redactor = new DefaultContentRedactor(new RedactionRules(
                List.of(), List.of(), List.of(), List.of(),
                List.of("Bearer\\s+[A-Za-z0-9._-]+")));
        ContentCandidate candidate = new ContentCandidate(
                ContentCandidate.Source.MODEL_INPUT,
                ContentCandidate.Format.TEXT,
                "text/plain",
                value);

        assertTimeout(Duration.ofSeconds(1), () -> {
            for (int iteration = 0; iteration < 100; iteration++) {
                assertThat(redactor.redact(candidate))
                        .isInstanceOf(RedactionResult.Captured.class);
            }
        });
    }

    private static void assertSafeConfigurationFailure(
            Runnable construction,
            String propertyName,
            String secret) {
        assertThatThrownBy(construction::run)
                .isInstanceOfSatisfying(
                        RedactionConfigurationException.class,
                        failure -> {
                            assertThat(failure.code()).isEqualTo("ST_CONFIG_REDACTION_RULE");
                            assertThat(failure.propertyName()).isEqualTo(propertyName);
                            assertThat(failure.getMessage())
                                    .contains("ST_CONFIG_REDACTION_RULE", propertyName)
                                    .doesNotContain(secret);
                        });
    }
}
