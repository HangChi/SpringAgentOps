package io.springagentops.github.internal;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import io.springagentops.evaluation.BaselineComparisonManagement;
import io.springagentops.evaluation.ComparisonEngine;
import io.springagentops.evaluation.EvaluationManagement;
import io.springagentops.evaluation.QualityGateEngine;
import io.springagentops.evaluation.QualityGateManagement;
import io.springagentops.github.EvaluationCommandPort;
import io.springagentops.github.PrCheckConfiguration;

public final class PlatformEvaluationCommandPort implements EvaluationCommandPort {
    private static final String ACTOR = "github-pr-check";
    private final EvaluationManagement evaluations;
    private final BaselineComparisonManagement comparisons;
    private final QualityGateManagement gates;
    private final URI detailsBase;

    public PlatformEvaluationCommandPort(
            EvaluationManagement evaluations, BaselineComparisonManagement comparisons,
            QualityGateManagement gates, URI detailsBase) {
        this.evaluations = evaluations;
        this.comparisons = comparisons;
        this.gates = gates;
        this.detailsBase = URI.create(detailsBase.toString().replaceAll("/+$", ""));
    }

    @Override
    public UUID start(Start command) {
        if (command.allowCandidateSecrets()) {
            throw new IllegalArgumentException("candidate-controlled code cannot receive secrets");
        }
        return evaluations.createRun(command.projectId(), ACTOR, command.idempotencyKey(),
                command.suiteId()).id();
    }

    @Override
    public Result inspect(UUID evaluationRunId, PrCheckConfiguration configuration) {
        EvaluationManagement.Run run = evaluations.getRun(
                configuration.projectId(), evaluationRunId).orElseThrow();
        return switch (run.status()) {
            case PENDING, RUNNING -> Result.running();
            case FAILED -> timeout(run.failureCode())
                    ? Result.timedOut("Evaluation timed out: " + safe(run.failureCode()),
                    details(configuration, run.id()))
                    : Result.executionError("Evaluation failed: " + safe(run.failureCode()),
                    details(configuration, run.id()));
            case CANCELLED -> Result.executionError(
                    "Evaluation was cancelled", details(configuration, run.id()));
            case COMPLETED -> completed(run, configuration);
        };
    }

    @Override
    public void cancel(String projectId, UUID evaluationRunId) {
        evaluations.cancel(projectId, ACTOR, evaluationRunId);
    }

    private Result completed(EvaluationManagement.Run run, PrCheckConfiguration configuration) {
        BaselineComparisonManagement.Comparison comparison = comparisons.compare(
                configuration.projectId(), ACTOR,
                "pr-check-comparison:" + run.id() + ":" + configuration.baselineChannel(),
                new BaselineComparisonManagement.CreateComparison(
                        configuration.suiteId(), configuration.baselineChannel(), run.id()));
        QualityGateManagement.GateEvaluation gate = gates.evaluate(
                configuration.projectId(), ACTOR, configuration.gateId(),
                configuration.gateVersion(), comparison.id());
        String metrics = metrics(comparison.result());
        List<String> failures = failures(configuration.projectId(), run.id());
        String details = details(configuration, run.id());
        return switch (gate.status()) {
            case PASSED -> Result.passed(metrics, details);
            case FAILED -> Result.failed(metrics, details, failures);
            case NOT_EVALUATED -> Result.notEvaluated(metrics, details);
        };
    }

    private List<String> failures(String projectId, UUID runId) {
        return evaluations.listCases(projectId, runId).stream()
                .filter(item -> item.status() == EvaluationManagement.CaseStatus.FAILED
                        || item.status() == EvaluationManagement.CaseStatus.ERROR)
                .sorted(Comparator.comparing(EvaluationManagement.CaseResult::caseId))
                .limit(10)
                .map(item -> item.caseId() + ": " + item.status()
                        + (item.errorCode() == null ? "" : " (" + item.errorCode() + ")"))
                .toList();
    }

    private static String metrics(ComparisonEngine.Result result) {
        List<String> lines = new ArrayList<>();
        result.metrics().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
                .forEach(entry -> {
                    ComparisonEngine.Metric value = entry.getValue();
                    lines.add(entry.getKey() + ": baseline=" + number(value.baseline())
                            + ", candidate=" + number(value.candidate())
                            + ", delta=" + number(value.relativeDelta()));
                });
        lines.add("coverage: baseline=" + result.coverage().baseline().evaluable()
                + "/" + result.coverage().unionCases() + ", candidate="
                + result.coverage().candidate().evaluable()
                + "/" + result.coverage().unionCases());
        return String.join("\n", lines);
    }

    private String details(PrCheckConfiguration configuration, UUID runId) {
        return detailsBase + "/projects/" + configuration.projectId()
                + "/evaluations/" + runId;
    }

    private static String number(Double value) {
        return value == null ? "unavailable"
                : String.format(Locale.ROOT, "%.6g", value);
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "unknown infrastructure error" : value;
    }

    private static boolean timeout(String value) {
        return value != null && value.toUpperCase(Locale.ROOT).contains("TIMEOUT");
    }
}
