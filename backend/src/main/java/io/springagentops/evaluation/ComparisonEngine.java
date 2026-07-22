package io.springagentops.evaluation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

public final class ComparisonEngine {
    public static final String ALGORITHM_VERSION = "1.0.0";

    public Result compare(RunProjection baseline, RunProjection candidate) {
        Objects.requireNonNull(baseline, "baseline is required");
        Objects.requireNonNull(candidate, "candidate is required");
        if (!baseline.datasetVersionId().equals(candidate.datasetVersionId())) {
            throw new EvaluationException(422, "DATASET_VERSION_MISMATCH",
                    "baseline and candidate must use the same dataset version");
        }
        Map<String, CaseProjection> baselineById = index(baseline.cases());
        Map<String, CaseProjection> candidateById = index(candidate.cases());
        LinkedHashMap<String, Metric> metrics = new LinkedHashMap<>();
        metrics.put("SUCCESS_RATE", compare(samples(successRate(baseline.cases()), evaluable(baseline.cases())),
                samples(successRate(candidate.cases()), evaluable(candidate.cases())), "RATIO", null));
        metrics.put("AVERAGE_SCORE", compare(averageScores(baseline.cases()), averageScores(candidate.cases()),
                "SCORE", null));
        CostSamples baselineCost = costs(baseline.cases());
        CostSamples candidateCost = costs(candidate.cases());
        String costReason = currenciesComparable(baselineCost, candidateCost) ? null : "CURRENCY_MISMATCH";
        String costUnit = costReason == null && baselineCost.currency() != null
                ? baselineCost.currency() + "_MICROS" : null;
        metrics.put("AVERAGE_COST_MICROS", compare(baselineCost.samples(), candidateCost.samples(),
                costUnit, costReason));
        metrics.put("AVERAGE_LATENCY_MS", compare(averageLongs(baseline.cases(), CaseProjection::durationMs),
                averageLongs(candidate.cases(), CaseProjection::durationMs), "MILLISECONDS", null));
        metrics.put("P95_LATENCY_MS", compare(percentile(baseline.cases(), CaseProjection::durationMs, 0.95),
                percentile(candidate.cases(), CaseProjection::durationMs, 0.95), "MILLISECONDS", null));
        metrics.put("TOOL_ERROR_RATE", compare(toolErrorRate(baseline.cases()),
                toolErrorRate(candidate.cases()), "RATIO", null));
        return new Result(ALGORITHM_VERSION, Collections.unmodifiableMap(metrics),
                classify(baselineById, candidateById),
                new Coverage(union(baselineById, candidateById).size(), coverage(baseline.cases()),
                        coverage(candidate.cases())));
    }

    private static Samples averageScores(List<CaseProjection> cases) {
        List<Double> values = cases.stream().flatMap(item -> item.scores().stream())
                .filter(value -> value != null && Double.isFinite(value)).toList();
        return average(values);
    }

    private static Samples averageLongs(List<CaseProjection> cases, Function<CaseProjection, Long> extractor) {
        List<Double> values = cases.stream().map(extractor).filter(Objects::nonNull)
                .map(Long::doubleValue).toList();
        return average(values);
    }

    private static Samples percentile(List<CaseProjection> cases, Function<CaseProjection, Long> extractor,
                                      double quantile) {
        List<Long> values = new ArrayList<>(cases.stream().map(extractor).filter(Objects::nonNull).toList());
        if (values.isEmpty()) return new Samples(null, 0);
        values.sort(Long::compareTo);
        int rank = Math.max(1, (int) Math.ceil(quantile * values.size()));
        return new Samples(values.get(rank - 1).doubleValue(), values.size());
    }

    private static CostSamples costs(List<CaseProjection> cases) {
        List<CaseProjection> measured = cases.stream().filter(item -> item.costMicros() != null).toList();
        Samples samples = average(measured.stream().map(item -> item.costMicros().doubleValue()).toList());
        Set<String> currencies = new TreeSet<>();
        measured.stream().map(CaseProjection::currency).filter(Objects::nonNull).forEach(currencies::add);
        String currency = currencies.size() == 1 && measured.stream().allMatch(item -> item.currency() != null)
                ? currencies.iterator().next() : null;
        return new CostSamples(samples, currency, measured.isEmpty() || currency != null);
    }

    private static boolean currenciesComparable(CostSamples baseline, CostSamples candidate) {
        if (baseline.samples().count() == 0 || candidate.samples().count() == 0) return true;
        return baseline.validCurrency() && candidate.validCurrency()
                && Objects.equals(baseline.currency(), candidate.currency());
    }

    private static Samples toolErrorRate(List<CaseProjection> cases) {
        List<Long> measured = cases.stream().map(CaseProjection::toolErrorCount).filter(Objects::nonNull).toList();
        if (measured.isEmpty()) return new Samples(null, 0);
        long errors = measured.stream().filter(value -> value > 0).count();
        return new Samples((double) errors / measured.size(), measured.size());
    }

    private static double successRate(List<CaseProjection> cases) {
        int denominator = evaluable(cases);
        if (denominator == 0) return Double.NaN;
        long passed = cases.stream().filter(item -> "PASSED".equals(item.status())).count();
        return (double) passed / denominator;
    }

    private static int evaluable(List<CaseProjection> cases) {
        return (int) cases.stream().filter(item -> Set.of("PASSED", "FAILED").contains(item.status())).count();
    }

    private static Samples samples(double value, int count) {
        return count == 0 || !Double.isFinite(value) ? new Samples(null, 0) : new Samples(value, count);
    }

    private static Samples average(List<Double> values) {
        if (values.isEmpty()) return new Samples(null, 0);
        double sum = 0;
        double compensation = 0;
        for (double value : values) {
            double adjusted = value - compensation;
            double next = sum + adjusted;
            compensation = (next - sum) - adjusted;
            sum = next;
        }
        return new Samples(sum / values.size(), values.size());
    }

    private static Metric compare(Samples baseline, Samples candidate, String unit, String forcedReason) {
        if (baseline.value() == null || candidate.value() == null) {
            return new Metric(baseline.value(), candidate.value(), null, null,
                    baseline.count(), candidate.count(), unit, "MEASUREMENT_MISSING");
        }
        if (forcedReason != null) {
            return new Metric(baseline.value(), candidate.value(), null, null,
                    baseline.count(), candidate.count(), unit, forcedReason);
        }
        double absolute = candidate.value() - baseline.value();
        if (baseline.value() == 0.0d) {
            return new Metric(baseline.value(), candidate.value(), absolute, null,
                    baseline.count(), candidate.count(), unit, "BASELINE_ZERO");
        }
        return new Metric(baseline.value(), candidate.value(), absolute, absolute / baseline.value(),
                baseline.count(), candidate.count(), unit, null);
    }

    private static CaseChanges classify(Map<String, CaseProjection> baseline, Map<String, CaseProjection> candidate) {
        List<String> newFailures = new ArrayList<>();
        List<String> fixed = new ArrayList<>();
        List<String> stillFailed = new ArrayList<>();
        List<String> stillPassed = new ArrayList<>();
        List<String> incomparable = new ArrayList<>();
        for (String id : union(baseline, candidate)) {
            String before = baseline.containsKey(id) ? baseline.get(id).status() : null;
            String after = candidate.containsKey(id) ? candidate.get(id).status() : null;
            if ("PASSED".equals(before) && "FAILED".equals(after)) newFailures.add(id);
            else if ("FAILED".equals(before) && "PASSED".equals(after)) fixed.add(id);
            else if ("FAILED".equals(before) && "FAILED".equals(after)) stillFailed.add(id);
            else if ("PASSED".equals(before) && "PASSED".equals(after)) stillPassed.add(id);
            else incomparable.add(id);
        }
        return new CaseChanges(List.copyOf(newFailures), List.copyOf(fixed), List.copyOf(stillFailed),
                List.copyOf(stillPassed), List.copyOf(incomparable));
    }

    private static TreeSet<String> union(Map<String, CaseProjection> baseline,
                                         Map<String, CaseProjection> candidate) {
        TreeSet<String> union = new TreeSet<>(baseline.keySet());
        union.addAll(candidate.keySet());
        return union;
    }

    private static SideCoverage coverage(List<CaseProjection> cases) {
        int evaluable = evaluable(cases);
        int errors = (int) cases.stream().filter(item -> "ERROR".equals(item.status())).count();
        int cancelled = (int) cases.stream().filter(item -> "CANCELLED".equals(item.status())).count();
        return new SideCoverage(cases.size(), evaluable, errors, cancelled);
    }

    private static Map<String, CaseProjection> index(List<CaseProjection> cases) {
        Map<String, CaseProjection> result = new LinkedHashMap<>();
        for (CaseProjection item : cases) {
            if (result.put(item.caseId(), item) != null) {
                throw new IllegalArgumentException("duplicate caseId " + item.caseId());
            }
        }
        return result;
    }

    public record RunProjection(UUID runId, UUID datasetVersionId, List<CaseProjection> cases) {
        public RunProjection {
            Objects.requireNonNull(runId, "runId is required");
            Objects.requireNonNull(datasetVersionId, "datasetVersionId is required");
            cases = cases == null ? List.of() : List.copyOf(cases);
        }
    }

    public record CaseProjection(String caseId, String status, Long durationMs, Long costMicros,
                                 String currency, Long toolErrorCount, List<Double> scores) {
        public CaseProjection {
            if (caseId == null || caseId.isBlank()) throw new IllegalArgumentException("caseId is required");
            if (!Set.of("PENDING", "RUNNING", "PASSED", "FAILED", "ERROR", "CANCELLED").contains(status)) {
                throw new IllegalArgumentException("invalid case status");
            }
            scores = scores == null ? List.of() : List.copyOf(scores);
        }
    }

    public record Metric(Double baseline, Double candidate, Double absoluteDelta, Double relativeDelta,
                         int baselineSampleCount, int candidateSampleCount, String unit,
                         String availabilityReason) { }
    public record CaseChanges(List<String> newFailures, List<String> fixed, List<String> stillFailed,
                              List<String> stillPassed, List<String> incomparable) { }
    public record SideCoverage(int total, int evaluable, int errors, int cancelled) { }
    public record Coverage(int unionCases, SideCoverage baseline, SideCoverage candidate) { }
    public record Result(String algorithmVersion, Map<String, Metric> metrics,
                         CaseChanges caseChanges, Coverage coverage) { }
    private record Samples(Double value, int count) { }
    private record CostSamples(Samples samples, String currency, boolean validCurrency) { }
}
