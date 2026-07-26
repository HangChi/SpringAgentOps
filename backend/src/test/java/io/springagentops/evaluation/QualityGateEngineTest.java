package io.springagentops.evaluation;

import static io.springagentops.evaluation.QualityGateEngine.MissingPolicy.FAIL;
import static io.springagentops.evaluation.QualityGateEngine.MissingPolicy.NOT_EVALUATED;
import static io.springagentops.evaluation.QualityGateEngine.ReasonCode.CORE_CASE_FAILED;
import static io.springagentops.evaluation.QualityGateEngine.ReasonCode.COVERAGE_INSUFFICIENT;
import static io.springagentops.evaluation.QualityGateEngine.ReasonCode.DISABLED;
import static io.springagentops.evaluation.QualityGateEngine.ReasonCode.METRIC_UNAVAILABLE;
import static io.springagentops.evaluation.QualityGateEngine.ReasonCode.SECURITY_FAILED;
import static io.springagentops.evaluation.QualityGateEngine.ReasonCode.THRESHOLD_EXCEEDED;
import static io.springagentops.evaluation.QualityGateEngine.ReasonCode.THRESHOLD_MET;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.AVERAGE_COST_MAX_INCREASE_PERCENT;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.AVERAGE_SCORE_MINIMUM;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.CORE_CASES_MUST_PASS;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.P95_LATENCY_MAX_INCREASE_PERCENT;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.SECURITY_EVALUATOR_ZERO_FAILURES;
import static io.springagentops.evaluation.QualityGateEngine.RuleType.SUCCESS_RATE_MAX_DROP_PERCENT;
import static io.springagentops.evaluation.QualityGateEngine.Status.FAILED;
import static io.springagentops.evaluation.QualityGateEngine.Status.PASSED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

final class QualityGateEngineTest {
    private static final UUID VERSION_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final String COMPARISON_DIGEST = "a".repeat(64);
    private final QualityGateEngine engine = new QualityGateEngine();

    @Test
    void approvesOnlyClosedRuleSchemas() {
        assertThatThrownBy(() -> new QualityGateEngine.Rule("score", AVERAGE_SCORE_MINIMUM,
                null, NOT_EVALUATED, null, Set.of(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("threshold");
        assertThatThrownBy(() -> new QualityGateEngine.Rule("security",
                SECURITY_EVALUATOR_ZERO_FAILURES, null, NOT_EVALUATED, null, Set.of(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("selector");
        assertThatThrownBy(() -> new QualityGateEngine.Rule("core", CORE_CASES_MUST_PASS,
                null, NOT_EVALUATED, null, Set.of(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("caseIds");
        assertThatThrownBy(() -> metricRule("bad-coverage", SUCCESS_RATE_MAX_DROP_PERCENT, 2, 1.01))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("minCoverage");
    }

    @Test
    void allSixRulesPassAtTheirInclusiveBoundaries() {
        List<QualityGateEngine.Rule> rules = List.of(
                metricRule("success", SUCCESS_RATE_MAX_DROP_PERCENT, 2, 1.0),
                metricRule("score", AVERAGE_SCORE_MINIMUM, 0.8, null),
                metricRule("cost", AVERAGE_COST_MAX_INCREASE_PERCENT, 5, 1.0),
                metricRule("latency", P95_LATENCY_MAX_INCREASE_PERCENT, 10, 1.0),
                new QualityGateEngine.Rule("security", SECURITY_EVALUATOR_ZERO_FAILURES,
                        null, NOT_EVALUATED, null, Set.of(),
                        new QualityGateEngine.EvaluatorSelector("security", null)),
                new QualityGateEngine.Rule("core", CORE_CASES_MUST_PASS,
                        null, NOT_EVALUATED, null, Set.of("checkout", "login"), null));
        QualityGateEngine.Input input = input(metrics(-0.02, 0.8, 0.05, 0.10, 2, 2),
                List.of(
                        candidate("checkout", "PASSED", outcome("guard", "security", "PASS")),
                        candidate("login", "PASSED", outcome("guard", "security", "PASS"))));

        QualityGateEngine.Evaluation result = engine.evaluate(version(true, rules), input);

        assertThat(result.status()).isEqualTo(PASSED);
        assertThat(result.ruleResults()).extracting(QualityGateEngine.RuleResult::reasonCode)
                .containsOnly(THRESHOLD_MET);
        assertThat(result.ruleResults()).extracting(QualityGateEngine.RuleResult::ruleId)
                .containsExactly("core", "cost", "latency", "score", "security", "success");
    }

    @Test
    void reportsEveryFailureWithoutShortCircuiting() {
        List<QualityGateEngine.Rule> rules = List.of(
                metricRule("success", SUCCESS_RATE_MAX_DROP_PERCENT, 2, null),
                metricRule("score", AVERAGE_SCORE_MINIMUM, 0.8, null),
                metricRule("cost", AVERAGE_COST_MAX_INCREASE_PERCENT, 5, null),
                metricRule("latency", P95_LATENCY_MAX_INCREASE_PERCENT, 10, null),
                new QualityGateEngine.Rule("security", SECURITY_EVALUATOR_ZERO_FAILURES,
                        null, NOT_EVALUATED, null, Set.of(),
                        new QualityGateEngine.EvaluatorSelector("security", null)),
                new QualityGateEngine.Rule("core", CORE_CASES_MUST_PASS,
                        null, NOT_EVALUATED, null, Set.of("checkout"), null));
        QualityGateEngine.Input input = input(metrics(-0.03, 0.7, 0.06, 0.11, 1, 1),
                List.of(candidate("checkout", "FAILED", outcome("guard", "security", "FAIL"))));

        QualityGateEngine.Evaluation result = engine.evaluate(version(true, rules), input);

        assertThat(result.status()).isEqualTo(FAILED);
        assertThat(result.ruleResults()).hasSize(6);
        assertThat(result.ruleResults()).extracting(QualityGateEngine.RuleResult::reasonCode)
                .containsExactly(CORE_CASE_FAILED, THRESHOLD_EXCEEDED, THRESHOLD_EXCEEDED,
                        THRESHOLD_EXCEEDED, SECURITY_FAILED, THRESHOLD_EXCEEDED);
    }

    @Test
    void missingMetricsAndCoverageNeverBecomePasses() {
        var unavailable = new ComparisonEngine.Metric(1.0, null, null, null,
                2, 0, "RATIO", "MEASUREMENT_MISSING");
        Map<String, ComparisonEngine.Metric> metrics = metrics(0, 1, 0, 0, 2, 2);
        metrics.put("SUCCESS_RATE", unavailable);
        metrics.put("AVERAGE_COST_MICROS", new ComparisonEngine.Metric(
                100.0, 105.0, 5.0, 0.05, 2, 0, "USD_MICROS", null));
        List<QualityGateEngine.Rule> rules = List.of(
                metricRule("missing", SUCCESS_RATE_MAX_DROP_PERCENT, 2, null),
                metricRule("coverage", AVERAGE_COST_MAX_INCREASE_PERCENT, 5, 0.75));

        QualityGateEngine.Evaluation result = engine.evaluate(version(true, rules),
                input(metrics, List.of(candidate("only", "PASSED"))));

        assertThat(result.status()).isEqualTo(QualityGateEngine.Status.NOT_EVALUATED);
        assertThat(result.ruleResults()).extracting(QualityGateEngine.RuleResult::reasonCode)
                .containsExactly(COVERAGE_INSUFFICIENT, METRIC_UNAVAILABLE);
    }

    @Test
    void explicitFailClosedPolicyTurnsMissingSecurityAndCoreInputsIntoFailures() {
        List<QualityGateEngine.Rule> rules = List.of(
                new QualityGateEngine.Rule("security", SECURITY_EVALUATOR_ZERO_FAILURES,
                        null, FAIL, null, Set.of(),
                        new QualityGateEngine.EvaluatorSelector(null, "critical")),
                new QualityGateEngine.Rule("core", CORE_CASES_MUST_PASS,
                        null, FAIL, null, Set.of("missing-case"), null));

        QualityGateEngine.Evaluation result = engine.evaluate(version(true, rules),
                input(metrics(0, 1, 0, 0, 1, 1), List.of(candidate("other", "PASSED"))));

        assertThat(result.status()).isEqualTo(FAILED);
        assertThat(result.ruleResults()).extracting(QualityGateEngine.RuleResult::reasonCode)
                .containsExactly(METRIC_UNAVAILABLE, METRIC_UNAVAILABLE);
    }

    @Test
    void failedRulesTakePrecedenceOverNotEvaluatedRules() {
        var missing = new ComparisonEngine.Metric(null, null, null, null,
                0, 0, null, "MEASUREMENT_MISSING");
        Map<String, ComparisonEngine.Metric> metrics = metrics(0, 0.7, 0, 0, 1, 1);
        metrics.put("SUCCESS_RATE", missing);

        QualityGateEngine.Evaluation result = engine.evaluate(version(true, List.of(
                        metricRule("missing", SUCCESS_RATE_MAX_DROP_PERCENT, 2, null),
                        metricRule("failed", AVERAGE_SCORE_MINIMUM, 0.8, null))),
                input(metrics, List.of(candidate("a", "PASSED"))));

        assertThat(result.status()).isEqualTo(FAILED);
    }

    @Test
    void ruleOrderDoesNotChangeResultsOrDigest() {
        List<QualityGateEngine.Rule> rules = new ArrayList<>(List.of(
                metricRule("success", SUCCESS_RATE_MAX_DROP_PERCENT, 2, null),
                metricRule("score", AVERAGE_SCORE_MINIMUM, 0.8, null),
                metricRule("cost", AVERAGE_COST_MAX_INCREASE_PERCENT, 5, null)));
        QualityGateEngine.Input input = input(metrics(-0.01, 0.9, 0.02, 0.03, 3, 3),
                List.of(candidate("a", "PASSED")));
        QualityGateEngine.Evaluation ordered = engine.evaluate(version(true, rules), input);
        for (int seed = 0; seed < 100; seed++) {
            Collections.shuffle(rules, new Random(seed));
            assertThat(engine.evaluate(version(true, rules), input)).isEqualTo(ordered);
        }
        assertThat(ordered.resultDigest()).matches("[0-9a-f]{64}");
    }

    @Test
    void disabledVersionReturnsAnExplicitNotEvaluatedResultForEveryRule() {
        QualityGateEngine.Evaluation result = engine.evaluate(version(false, List.of(
                        metricRule("success", SUCCESS_RATE_MAX_DROP_PERCENT, 2, null),
                        metricRule("score", AVERAGE_SCORE_MINIMUM, 0.8, null))),
                input(metrics(0, 1, 0, 0, 1, 1), List.of(candidate("a", "PASSED"))));

        assertThat(result.status()).isEqualTo(QualityGateEngine.Status.NOT_EVALUATED);
        assertThat(result.ruleResults()).extracting(QualityGateEngine.RuleResult::reasonCode)
                .containsOnly(DISABLED);
    }

    private static QualityGateEngine.Rule metricRule(String id, QualityGateEngine.RuleType type,
                                                      double threshold, Double minCoverage) {
        return new QualityGateEngine.Rule(id, type, threshold, NOT_EVALUATED,
                minCoverage, Set.of(), null);
    }

    private static QualityGateEngine.GateVersion version(boolean enabled,
                                                         List<QualityGateEngine.Rule> rules) {
        return new QualityGateEngine.GateVersion(VERSION_ID, enabled, rules);
    }

    private static QualityGateEngine.Input input(Map<String, ComparisonEngine.Metric> metrics,
                                                 List<QualityGateEngine.CaseOutcome> cases) {
        var side = new ComparisonEngine.SideCoverage(cases.size(), cases.size(), 0, 0);
        return new QualityGateEngine.Input(COMPARISON_DIGEST,
                new ComparisonEngine.Result(ComparisonEngine.ALGORITHM_VERSION, metrics,
                        new ComparisonEngine.CaseChanges(List.of(), List.of(), List.of(), List.of(), List.of()),
                        new ComparisonEngine.Coverage(cases.size(), side, side)), cases);
    }

    private static Map<String, ComparisonEngine.Metric> metrics(double successDelta, double score,
                                                                 double costDelta, double latencyDelta,
                                                                 int sampleCount, int unionCases) {
        Map<String, ComparisonEngine.Metric> metrics = new LinkedHashMap<>();
        metrics.put("SUCCESS_RATE", metric(1.0, 1.0 + successDelta, successDelta, sampleCount));
        metrics.put("AVERAGE_SCORE", metric(1.0, score, score - 1.0, sampleCount));
        metrics.put("AVERAGE_COST_MICROS", metric(100.0, 100.0 * (1.0 + costDelta), costDelta, sampleCount));
        metrics.put("P95_LATENCY_MS", metric(100.0, 100.0 * (1.0 + latencyDelta), latencyDelta, sampleCount));
        if (unionCases > sampleCount) {
            var side = new ComparisonEngine.Metric(100.0, 100.0 * (1.0 + costDelta),
                    100.0 * costDelta, costDelta, unionCases, sampleCount, "USD_MICROS", null);
            metrics.put("AVERAGE_COST_MICROS", side);
        }
        return metrics;
    }

    private static ComparisonEngine.Metric metric(double baseline, double candidate,
                                                   double relativeDelta, int samples) {
        return new ComparisonEngine.Metric(baseline, candidate, candidate - baseline, relativeDelta,
                samples, samples, "RATIO", null);
    }

    private static QualityGateEngine.CaseOutcome candidate(
            String caseId, String status, QualityGateEngine.EvaluatorOutcome... outcomes) {
        return new QualityGateEngine.CaseOutcome(caseId, status, List.of(outcomes));
    }

    private static QualityGateEngine.EvaluatorOutcome outcome(String reference, String type,
                                                               String outcome) {
        return new QualityGateEngine.EvaluatorOutcome(reference, type, Set.of("critical"), outcome);
    }
}
