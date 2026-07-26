package io.springagentops.evaluation;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public final class QualityGateEngine {
    public Evaluation evaluate(GateVersion gate, Input input) {
        Objects.requireNonNull(gate, "gate is required");
        Objects.requireNonNull(input, "input is required");
        List<RuleResult> results = gate.rules().stream()
                .map(rule -> gate.enabled() ? evaluate(rule, input) : disabled(rule))
                .sorted(Comparator.comparing(RuleResult::ruleId))
                .toList();
        Status status = overall(results);
        return new Evaluation(status, results, digest(gate.id(), input.comparisonDigest(), status, results));
    }

    private RuleResult evaluate(Rule rule, Input input) {
        return switch (rule.type()) {
            case SUCCESS_RATE_MAX_DROP_PERCENT ->
                    maximumRelative(rule, input, "SUCCESS_RATE", true);
            case AVERAGE_SCORE_MINIMUM -> minimumAbsolute(rule, input, "AVERAGE_SCORE");
            case AVERAGE_COST_MAX_INCREASE_PERCENT ->
                    maximumRelative(rule, input, "AVERAGE_COST_MICROS", false);
            case P95_LATENCY_MAX_INCREASE_PERCENT ->
                    maximumRelative(rule, input, "P95_LATENCY_MS", false);
            case SECURITY_EVALUATOR_ZERO_FAILURES -> security(rule, input.candidateCases());
            case CORE_CASES_MUST_PASS -> coreCases(rule, input.candidateCases());
        };
    }

    private RuleResult maximumRelative(Rule rule, Input input, String metricName, boolean drop) {
        ComparisonEngine.Metric metric = input.comparison().metrics().get(metricName);
        if (metric == null || metric.relativeDelta() == null || metric.availabilityReason() != null) {
            return unavailable(rule, ReasonCode.METRIC_UNAVAILABLE);
        }
        if (rule.minCoverage() != null) {
            int union = input.comparison().coverage().unionCases();
            double coverage = union == 0 ? 0 : (double) metric.candidateSampleCount() / union;
            if (coverage < rule.minCoverage()) {
                return unavailable(rule, ReasonCode.COVERAGE_INSUFFICIENT);
            }
        }
        double actual = metric.relativeDelta() * 100.0 * (drop ? -1.0 : 1.0);
        return threshold(rule, actual, actual <= rule.threshold());
    }

    private RuleResult minimumAbsolute(Rule rule, Input input, String metricName) {
        ComparisonEngine.Metric metric = input.comparison().metrics().get(metricName);
        if (metric == null || metric.candidate() == null || metric.availabilityReason() != null) {
            return unavailable(rule, ReasonCode.METRIC_UNAVAILABLE);
        }
        return threshold(rule, metric.candidate(), metric.candidate() >= rule.threshold());
    }

    private RuleResult security(Rule rule, List<CaseOutcome> cases) {
        List<EvaluatorOutcome> matching = cases.stream().flatMap(item -> item.evaluators().stream())
                .filter(item -> rule.evaluatorSelector().matches(item)).toList();
        if (matching.isEmpty()) return unavailable(rule, ReasonCode.METRIC_UNAVAILABLE);
        long failures = matching.stream().filter(item -> "FAIL".equals(item.outcome())).count();
        if (failures > 0) {
            return new RuleResult(rule.id(), rule.type(), Status.FAILED, 0.0,
                    (double) failures, ReasonCode.SECURITY_FAILED);
        }
        if (matching.stream().anyMatch(item -> !"PASS".equals(item.outcome()))) {
            return unavailable(rule, ReasonCode.METRIC_UNAVAILABLE);
        }
        return new RuleResult(rule.id(), rule.type(), Status.PASSED, 0.0,
                0.0, ReasonCode.THRESHOLD_MET);
    }

    private RuleResult coreCases(Rule rule, List<CaseOutcome> cases) {
        Map<String, CaseOutcome> byId = new HashMap<>();
        cases.forEach(item -> byId.put(item.caseId(), item));
        long failed = rule.caseIds().stream().map(byId::get).filter(Objects::nonNull)
                .filter(item -> "FAILED".equals(item.status())).count();
        long passed = rule.caseIds().stream().map(byId::get).filter(Objects::nonNull)
                .filter(item -> "PASSED".equals(item.status())).count();
        if (failed > 0) {
            return new RuleResult(rule.id(), rule.type(), Status.FAILED,
                    (double) rule.caseIds().size(), (double) passed,
                    ReasonCode.CORE_CASE_FAILED);
        }
        boolean unavailable = rule.caseIds().stream().map(byId::get)
                .anyMatch(item -> item == null || !"PASSED".equals(item.status()));
        if (unavailable) return unavailable(rule, ReasonCode.METRIC_UNAVAILABLE);
        return new RuleResult(rule.id(), rule.type(), Status.PASSED,
                (double) rule.caseIds().size(), (double) rule.caseIds().size(),
                ReasonCode.THRESHOLD_MET);
    }

    private static RuleResult threshold(Rule rule, double actual, boolean passed) {
        return new RuleResult(rule.id(), rule.type(), passed ? Status.PASSED : Status.FAILED,
                rule.threshold(), actual,
                passed ? ReasonCode.THRESHOLD_MET : ReasonCode.THRESHOLD_EXCEEDED);
    }

    private static RuleResult unavailable(Rule rule, ReasonCode code) {
        return new RuleResult(rule.id(), rule.type(),
                rule.missingPolicy() == MissingPolicy.FAIL ? Status.FAILED : Status.NOT_EVALUATED,
                expected(rule), null, code);
    }

    private static Double expected(Rule rule) {
        return switch (rule.type()) {
            case SECURITY_EVALUATOR_ZERO_FAILURES -> 0.0;
            case CORE_CASES_MUST_PASS -> (double) rule.caseIds().size();
            default -> rule.threshold();
        };
    }

    private static RuleResult disabled(Rule rule) {
        return new RuleResult(rule.id(), rule.type(), Status.NOT_EVALUATED,
                expected(rule), null, ReasonCode.DISABLED);
    }

    private static Status overall(List<RuleResult> results) {
        if (results.stream().anyMatch(item -> item.status() == Status.FAILED)) return Status.FAILED;
        if (results.stream().anyMatch(item -> item.status() == Status.NOT_EVALUATED)) {
            return Status.NOT_EVALUATED;
        }
        return Status.PASSED;
    }

    private static String digest(UUID gateVersionId, String comparisonDigest, Status status,
                                 List<RuleResult> results) {
        StringBuilder canonical = new StringBuilder()
                .append(gateVersionId).append('|').append(comparisonDigest).append('|').append(status);
        results.forEach(item -> canonical.append('|').append(item.ruleId()).append(':')
                .append(item.type()).append(':').append(item.status()).append(':')
                .append(number(item.threshold())).append(':').append(number(item.actual())).append(':')
                .append(item.reasonCode()));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("cannot digest quality gate result", exception);
        }
    }

    private static String number(Double value) {
        return value == null ? "-" : BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    public enum RuleType {
        SUCCESS_RATE_MAX_DROP_PERCENT,
        AVERAGE_SCORE_MINIMUM,
        AVERAGE_COST_MAX_INCREASE_PERCENT,
        P95_LATENCY_MAX_INCREASE_PERCENT,
        SECURITY_EVALUATOR_ZERO_FAILURES,
        CORE_CASES_MUST_PASS
    }

    public enum MissingPolicy { NOT_EVALUATED, FAIL }
    public enum Status { PASSED, FAILED, NOT_EVALUATED }
    public enum ReasonCode {
        THRESHOLD_MET,
        THRESHOLD_EXCEEDED,
        METRIC_UNAVAILABLE,
        COVERAGE_INSUFFICIENT,
        CORE_CASE_FAILED,
        SECURITY_FAILED,
        DISABLED
    }

    public record EvaluatorSelector(String type, String tag) {
        public EvaluatorSelector {
            type = blankToNull(type);
            tag = blankToNull(tag);
            if (type == null && tag == null) {
                throw new IllegalArgumentException("evaluator selector requires type or tag");
            }
        }

        boolean matches(EvaluatorOutcome outcome) {
            return (type == null || type.equals(outcome.evaluatorType()))
                    && (tag == null || outcome.tags().contains(tag));
        }
    }

    public record Rule(String id, RuleType type, Double threshold, MissingPolicy missingPolicy,
                       Double minCoverage, Set<String> caseIds, EvaluatorSelector evaluatorSelector) {
        public Rule {
            if (id == null || id.isBlank() || id.length() > 64
                    || !id.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
                throw new IllegalArgumentException("rule id must be a lowercase slug");
            }
            Objects.requireNonNull(type, "rule type is required");
            missingPolicy = missingPolicy == null ? MissingPolicy.NOT_EVALUATED : missingPolicy;
            caseIds = caseIds == null ? Set.of()
                    : Collections.unmodifiableSet(new TreeSet<>(caseIds));
            if (minCoverage != null && (!Double.isFinite(minCoverage)
                    || minCoverage < 0 || minCoverage > 1)) {
                throw new IllegalArgumentException("minCoverage must be between 0 and 1");
            }
            boolean metric = switch (type) {
                case SUCCESS_RATE_MAX_DROP_PERCENT, AVERAGE_SCORE_MINIMUM,
                        AVERAGE_COST_MAX_INCREASE_PERCENT, P95_LATENCY_MAX_INCREASE_PERCENT -> true;
                default -> false;
            };
            if (metric && (threshold == null || !Double.isFinite(threshold))) {
                throw new IllegalArgumentException("threshold is required for metric rules");
            }
            if (type != RuleType.AVERAGE_SCORE_MINIMUM && threshold != null && threshold < 0) {
                throw new IllegalArgumentException("threshold must not be negative");
            }
            boolean supportsCoverage = type == RuleType.SUCCESS_RATE_MAX_DROP_PERCENT
                    || type == RuleType.AVERAGE_COST_MAX_INCREASE_PERCENT
                    || type == RuleType.P95_LATENCY_MAX_INCREASE_PERCENT;
            if (!supportsCoverage && minCoverage != null) {
                throw new IllegalArgumentException("minCoverage is not supported by this rule type");
            }
            if (type == RuleType.SECURITY_EVALUATOR_ZERO_FAILURES && evaluatorSelector == null) {
                throw new IllegalArgumentException("security rule requires evaluator selector");
            }
            if (type != RuleType.SECURITY_EVALUATOR_ZERO_FAILURES && evaluatorSelector != null) {
                throw new IllegalArgumentException("evaluator selector is only valid for security rules");
            }
            if (type == RuleType.CORE_CASES_MUST_PASS && caseIds.isEmpty()) {
                throw new IllegalArgumentException("core rule requires caseIds");
            }
            if (type != RuleType.CORE_CASES_MUST_PASS && !caseIds.isEmpty()) {
                throw new IllegalArgumentException("caseIds are only valid for core case rules");
            }
        }
    }

    public record GateVersion(UUID id, boolean enabled, List<Rule> rules) {
        public GateVersion {
            Objects.requireNonNull(id, "gate version id is required");
            rules = rules == null ? List.of() : List.copyOf(rules);
            Set<String> ids = new TreeSet<>();
            for (Rule rule : rules) {
                if (!ids.add(rule.id())) throw new IllegalArgumentException("duplicate rule id " + rule.id());
            }
        }
    }

    public record EvaluatorOutcome(String evaluatorRef, String evaluatorType, Set<String> tags,
                                   String outcome) {
        public EvaluatorOutcome {
            evaluatorRef = blankToNull(evaluatorRef);
            evaluatorType = blankToNull(evaluatorType);
            tags = tags == null ? Set.of() : Collections.unmodifiableSet(new TreeSet<>(tags));
            if (!Set.of("PASS", "FAIL", "ERROR").contains(outcome)) {
                throw new IllegalArgumentException("invalid evaluator outcome");
            }
        }
    }

    public record CaseOutcome(String caseId, String status, List<EvaluatorOutcome> evaluators) {
        public CaseOutcome {
            if (caseId == null || caseId.isBlank()) {
                throw new IllegalArgumentException("caseId is required");
            }
            if (!Set.of("PASSED", "FAILED", "ERROR", "CANCELLED").contains(status)) {
                throw new IllegalArgumentException("invalid candidate case status");
            }
            evaluators = evaluators == null ? List.of() : List.copyOf(evaluators);
        }
    }

    public record Input(String comparisonDigest, ComparisonEngine.Result comparison,
                        List<CaseOutcome> candidateCases) {
        public Input {
            if (comparisonDigest == null || !comparisonDigest.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("comparison digest must be sha256");
            }
            Objects.requireNonNull(comparison, "comparison is required");
            candidateCases = candidateCases == null ? List.of() : List.copyOf(candidateCases);
        }
    }

    public record RuleResult(String ruleId, RuleType type, Status status, Double threshold,
                             Double actual, ReasonCode reasonCode) { }
    public record Evaluation(Status status, List<RuleResult> ruleResults, String resultDigest) {
        public Evaluation {
            ruleResults = List.copyOf(ruleResults);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
