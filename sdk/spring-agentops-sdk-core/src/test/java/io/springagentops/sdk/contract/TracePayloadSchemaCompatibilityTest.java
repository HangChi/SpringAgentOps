package io.springagentops.sdk.contract;

import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

final class TracePayloadSchemaCompatibilityTest {

    private final TraceContractFixtures fixtures = TraceContractFixtures.load();

    @Test
    void canonicalFixtureMatchesTheTraceBatchSchema() {
        assertThat(fixtures.validate(fixtures.canonicalFixture()))
                .as("canonical valid TraceBatch fixture")
                .isEmpty();
    }

    @TestFactory
    Stream<DynamicTest> acceptsEveryPositiveSchemaVector() {
        return fixtures.positiveCases().stream()
                .map(testCase -> dynamicTest(testCase.name(), () ->
                        assertThat(fixtures.validate(fixtures.payloadFor(testCase)))
                                .as("positive schema case %s", testCase.name())
                                .isEmpty()));
    }

    @TestFactory
    Stream<DynamicTest> rejectsEveryNegativeSchemaVectorAtTheApprovedKeywordAndPath() {
        return fixtures.schemaCases().stream()
                .map(testCase -> dynamicTest(testCase.name(), () -> {
                    var violations = fixtures.validate(fixtures.payloadFor(testCase));
                    boolean matched = violations.stream().anyMatch(violation ->
                            violation.keyword().equals(testCase.expectedKeyword())
                                    && violation.instanceLocation().equals(testCase.expectedPath()));

                    assertThat(matched)
                            .as("schema case %s expected %s at %s but received %s",
                                    testCase.name(), testCase.expectedKeyword(),
                                    testCase.expectedPath(), violations)
                            .isTrue();
                }));
    }
}
