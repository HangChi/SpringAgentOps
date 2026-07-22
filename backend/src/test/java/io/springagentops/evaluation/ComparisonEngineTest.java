package io.springagentops.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class ComparisonEngineTest {
    private static final UUID DATASET = UUID.fromString("00000000-0000-0000-0000-000000000010");
    private static final ComparisonEngine ENGINE = new ComparisonEngine();
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void calculatesGoldenMetricsCoverageAndExclusiveCaseChanges() {
        var baseline = run("00000000-0000-0000-0000-000000000001", List.of(
                item("a", "PASSED", 100L, 100L, "USD", 0L, 1.0, 1.0),
                item("b", "FAILED", 200L, 300L, "USD", 1L, 0.0, 1.0),
                item("c", "ERROR", null, null, null, null)));
        var candidate = run("00000000-0000-0000-0000-000000000002", List.of(
                item("d", "PASSED", 50L, 100L, "USD", 0L, 1.0),
                item("b", "PASSED", 250L, 100L, "USD", 0L, 1.0, 1.0),
                item("a", "FAILED", 150L, 200L, "USD", 1L, 0.0, 1.0)));

        ComparisonEngine.Result result = ENGINE.compare(baseline, candidate);

        metric(result, "SUCCESS_RATE", 0.5, 2.0 / 3.0, 1.0 / 6.0, 1.0 / 3.0, 2, 3, null);
        metric(result, "AVERAGE_SCORE", 0.75, 0.8, 0.05, 1.0 / 15.0, 4, 5, null);
        metric(result, "AVERAGE_COST_MICROS", 200.0, 400.0 / 3.0, -200.0 / 3.0,
                -1.0 / 3.0, 2, 3, null);
        metric(result, "AVERAGE_LATENCY_MS", 150.0, 150.0, 0.0, 0.0, 2, 3, null);
        metric(result, "P95_LATENCY_MS", 200.0, 250.0, 50.0, 0.25, 2, 3, null);
        metric(result, "TOOL_ERROR_RATE", 0.5, 1.0 / 3.0, -1.0 / 6.0,
                -1.0 / 3.0, 2, 3, null);
        assertThat(result.metrics().get("AVERAGE_COST_MICROS").unit()).isEqualTo("USD_MICROS");
        assertThat(result.caseChanges().newFailures()).containsExactly("a");
        assertThat(result.caseChanges().fixed()).containsExactly("b");
        assertThat(result.caseChanges().stillFailed()).isEmpty();
        assertThat(result.caseChanges().stillPassed()).isEmpty();
        assertThat(result.caseChanges().incomparable()).containsExactly("c", "d");
        assertThat(result.coverage().unionCases()).isEqualTo(4);
        assertThat(result.coverage().baseline()).isEqualTo(new ComparisonEngine.SideCoverage(3, 2, 1, 0));
        assertThat(result.coverage().candidate()).isEqualTo(new ComparisonEngine.SideCoverage(3, 3, 0, 0));
    }

    @Test
    void zeroMissingAndCurrencyRulesNeverInventValues() {
        var baseline = run("00000000-0000-0000-0000-000000000003", List.of(
                item("a", "FAILED", null, 0L, "USD", null, 0.0)));
        var candidate = run("00000000-0000-0000-0000-000000000004", List.of(
                item("a", "PASSED", 10L, 5L, "EUR", null, 1.0)));

        ComparisonEngine.Result result = ENGINE.compare(baseline, candidate);

        assertThat(result.metrics().get("SUCCESS_RATE").absoluteDelta()).isEqualTo(1.0);
        assertThat(result.metrics().get("SUCCESS_RATE").relativeDelta()).isNull();
        assertThat(result.metrics().get("SUCCESS_RATE").availabilityReason()).isEqualTo("BASELINE_ZERO");
        assertThat(result.metrics().get("AVERAGE_LATENCY_MS").baseline()).isNull();
        assertThat(result.metrics().get("AVERAGE_LATENCY_MS").absoluteDelta()).isNull();
        assertThat(result.metrics().get("AVERAGE_LATENCY_MS").availabilityReason())
                .isEqualTo("MEASUREMENT_MISSING");
        assertThat(result.metrics().get("AVERAGE_COST_MICROS").baseline()).isEqualTo(0.0);
        assertThat(result.metrics().get("AVERAGE_COST_MICROS").candidate()).isEqualTo(5.0);
        assertThat(result.metrics().get("AVERAGE_COST_MICROS").absoluteDelta()).isNull();
        assertThat(result.metrics().get("AVERAGE_COST_MICROS").availabilityReason())
                .isEqualTo("CURRENCY_MISMATCH");
        assertThat(result.metrics().get("TOOL_ERROR_RATE").baseline()).isNull();
        assertThat(result.metrics().get("TOOL_ERROR_RATE").candidate()).isNull();
    }

    @Test
    void rejectsDifferentDatasetVersions() {
        ComparisonEngine.RunProjection baseline = run("00000000-0000-0000-0000-000000000005", List.of());
        ComparisonEngine.RunProjection candidate = new ComparisonEngine.RunProjection(
                UUID.fromString("00000000-0000-0000-0000-000000000006"), UUID.randomUUID(), List.of());

        assertThatThrownBy(() -> ENGINE.compare(baseline, candidate))
                .isInstanceOfSatisfying(EvaluationException.class,
                        error -> assertThat(error.code()).isEqualTo("DATASET_VERSION_MISMATCH"));
    }

    @Test
    void tenThousandCasesRemainDeterministicAndClassificationPartitionsTheUnion() throws Exception {
        List<ComparisonEngine.CaseProjection> baselineCases = cases(10_000, false);
        List<ComparisonEngine.CaseProjection> candidateCases = cases(10_000, true);
        var baseline = run("00000000-0000-0000-0000-000000000007", baselineCases);
        var candidate = run("00000000-0000-0000-0000-000000000008", candidateCases);

        long started = System.nanoTime();
        byte[] first = JSON.writeValueAsBytes(ENGINE.compare(baseline, candidate));
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;
        Collections.reverse(baselineCases);
        Collections.rotate(candidateCases, 317);
        ComparisonEngine.Result reordered = ENGINE.compare(
                run("00000000-0000-0000-0000-000000000007", baselineCases),
                run("00000000-0000-0000-0000-000000000008", candidateCases));

        assertThat(JSON.writeValueAsBytes(reordered)).isEqualTo(first);
        int classified = reordered.caseChanges().newFailures().size() + reordered.caseChanges().fixed().size()
                + reordered.caseChanges().stillFailed().size() + reordered.caseChanges().stillPassed().size()
                + reordered.caseChanges().incomparable().size();
        assertThat(classified).isEqualTo(reordered.coverage().unionCases()).isEqualTo(10_000);
        assertThat(elapsedMs).isLessThan(2_000);
    }

    private static void metric(ComparisonEngine.Result result, String name, double baseline, double candidate,
                               double absolute, double relative, int baselineSamples, int candidateSamples,
                               String reason) {
        ComparisonEngine.Metric metric = result.metrics().get(name);
        assertThat(metric.baseline()).isCloseTo(baseline, within());
        assertThat(metric.candidate()).isCloseTo(candidate, within());
        assertThat(metric.absoluteDelta()).isCloseTo(absolute, within());
        assertThat(metric.relativeDelta()).isCloseTo(relative, within());
        assertThat(metric.baselineSampleCount()).isEqualTo(baselineSamples);
        assertThat(metric.candidateSampleCount()).isEqualTo(candidateSamples);
        assertThat(metric.availabilityReason()).isEqualTo(reason);
    }

    private static org.assertj.core.data.Offset<Double> within() {
        return org.assertj.core.data.Offset.offset(0.000_000_001);
    }

    private static ComparisonEngine.RunProjection run(String id, List<ComparisonEngine.CaseProjection> cases) {
        return new ComparisonEngine.RunProjection(UUID.fromString(id), DATASET, cases);
    }

    private static ComparisonEngine.CaseProjection item(String id, String status, Long latency, Long cost,
                                                         String currency, Long toolErrors, Double... scores) {
        return new ComparisonEngine.CaseProjection(id, status, latency, cost, currency, toolErrors,
                List.of(scores));
    }

    private static List<ComparisonEngine.CaseProjection> cases(int count, boolean candidate) {
        List<ComparisonEngine.CaseProjection> cases = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            boolean passed = (index + (candidate ? 1 : 0)) % 3 != 0;
            cases.add(item("case-" + index, passed ? "PASSED" : "FAILED", (long) (index % 500),
                    (long) (index % 100), "USD", index % 17 == 0 ? 1L : 0L, passed ? 1.0 : 0.0));
        }
        return cases;
    }
}
