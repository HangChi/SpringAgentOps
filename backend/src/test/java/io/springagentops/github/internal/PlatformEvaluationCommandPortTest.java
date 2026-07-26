package io.springagentops.github.internal;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.evaluation.BaselineComparisonManagement;
import io.springagentops.evaluation.ComparisonEngine;
import io.springagentops.evaluation.EvaluationManagement;
import io.springagentops.evaluation.QualityGateEngine;
import io.springagentops.evaluation.QualityGateManagement;
import io.springagentops.github.EvaluationCommandPort;
import io.springagentops.github.PrCheckConfiguration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

final class PlatformEvaluationCommandPortTest {
    private final EvaluationManagement evaluations = mock(EvaluationManagement.class);
    private final BaselineComparisonManagement comparisons =
            mock(BaselineComparisonManagement.class);
    private final QualityGateManagement gates = mock(QualityGateManagement.class);
    private final PlatformEvaluationCommandPort port = new PlatformEvaluationCommandPort(
            evaluations, comparisons, gates, URI.create("https://agentops.example"));

    @Test
    void completedRunUsesConfiguredGateSnapshotAndReturnsFailureDetails() {
        UUID runId = UUID.randomUUID();
        UUID comparisonId = UUID.randomUUID();
        UUID gateEvaluationId = UUID.randomUUID();
        PrCheckConfiguration configuration = configuration();
        EvaluationManagement.Run run = run(runId, EvaluationManagement.RunStatus.COMPLETED, null);
        ComparisonEngine.Metric success = new ComparisonEngine.Metric(
                .91, .87, -.04, -.0439, 100, 100, "ratio", null);
        ComparisonEngine.Result metrics = new ComparisonEngine.Result(
                "v1", Map.of("SUCCESS_RATE", success),
                new ComparisonEngine.CaseChanges(List.of("case-b"), List.of(), List.of(),
                        List.of(), List.of()),
                new ComparisonEngine.Coverage(100,
                        new ComparisonEngine.SideCoverage(100, 100, 0, 0),
                        new ComparisonEngine.SideCoverage(100, 100, 0, 0)));
        BaselineComparisonManagement.Comparison comparison =
                new BaselineComparisonManagement.Comparison(
                        comparisonId, "project-a", configuration.suiteId(), "stable",
                        UUID.randomUUID(), runId, UUID.randomUUID(), "v1", metrics,
                        "a".repeat(64), Instant.parse("2026-07-26T05:00:00Z"));
        QualityGateManagement.GateEvaluation gate =
                new QualityGateManagement.GateEvaluation(
                        gateEvaluationId, "project-a", configuration.gateId(), UUID.randomUUID(),
                        4, comparisonId, "a".repeat(64), QualityGateEngine.Status.FAILED,
                        List.of(), Instant.parse("2026-07-26T05:00:00Z"), "b".repeat(64));
        when(evaluations.getRun("project-a", runId)).thenReturn(Optional.of(run));
        when(comparisons.compare(eq("project-a"), eq("github-pr-check"), any(), any()))
                .thenReturn(comparison);
        when(gates.evaluate("project-a", "github-pr-check",
                configuration.gateId(), 4, comparisonId)).thenReturn(gate);
        when(evaluations.listCases("project-a", runId)).thenReturn(List.of(
                new EvaluationManagement.CaseResult(
                        "case-b", EvaluationManagement.CaseStatus.FAILED, 1,
                        null, null, 10L, 5L, 2L, "USD", 0L,
                        null, List.of())));

        EvaluationCommandPort.Result result = port.inspect(runId, configuration);

        assertThat(result.state()).isEqualTo(EvaluationCommandPort.State.FAILED);
        assertThat(result.metrics()).contains("SUCCESS_RATE", "baseline=0.91", "candidate=0.87");
        assertThat(result.failures()).containsExactly("case-b: FAILED");
        assertThat(result.detailsUrl())
                .isEqualTo("https://agentops.example/projects/project-a/evaluations/" + runId);
    }

    @Test
    void timedOutRunnerIsTimedOutAndStartDisallowsCandidateSecrets() {
        UUID runId = UUID.randomUUID();
        when(evaluations.getRun("project-a", runId)).thenReturn(Optional.of(
                run(runId, EvaluationManagement.RunStatus.FAILED, "AGENT_TIMEOUT")));

        assertThat(port.inspect(runId, configuration()))
                .satisfies(result -> {
                    assertThat(result.state())
                            .isEqualTo(EvaluationCommandPort.State.TIMED_OUT);
                    assertThat(result.metrics()).contains("AGENT_TIMEOUT");
                });
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> port.start(
                new EvaluationCommandPort.Start(
                        "project-a", configuration().suiteId(), "a".repeat(40), "stable",
                        configuration().gateId(), 4, "execution-1", true))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static PrCheckConfiguration configuration() {
        return new PrCheckConfiguration(
                UUID.fromString("00000000-0000-0000-0000-000000000013"),
                "project-a", "R_repo",
                UUID.fromString("00000000-0000-0000-0000-000000000008"),
                "regression", "main", List.of("backend/**"), List.of(),
                "stable", UUID.fromString("00000000-0000-0000-0000-000000000011"),
                4L, true, 7L);
    }

    private static EvaluationManagement.Run run(
            UUID id, EvaluationManagement.RunStatus status, String failureCode) {
        EvaluationManagement.Limits limits =
                new EvaluationManagement.Limits(1, 30, 1, 1024, 100, 100, 1);
        EvaluationManagement.Snapshot snapshot = new EvaluationManagement.Snapshot(
                1, UUID.randomUUID(), "https://agent.example", List.of(), limits);
        return new EvaluationManagement.Run(id, "project-a", configuration().suiteId(),
                snapshot, status, false,
                new EvaluationManagement.Progress(1, 0, 0, 0, 1, 0, 0),
                failureCode, Instant.parse("2026-07-26T05:00:00Z"), null,
                Instant.parse("2026-07-26T05:01:00Z"));
    }
}
