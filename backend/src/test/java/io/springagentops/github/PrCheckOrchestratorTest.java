package io.springagentops.github;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class PrCheckOrchestratorTest {
    private static final String HEAD_A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String HEAD_B = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static final Instant NOW = Instant.parse("2026-07-26T05:00:00Z");
    private final InMemoryPrCheckStore store = new InMemoryPrCheckStore();
    private final StubPullRequests pullRequests = new StubPullRequests();
    private final StubChecks checks = new StubChecks();
    private final StubEvaluations evaluations = new StubEvaluations();
    private PrCheckOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        store.saveConfiguration(configuration());
        pullRequests.snapshot = snapshot(HEAD_A, false);
        orchestrator = new PrCheckOrchestrator(store, pullRequests, checks, evaluations,
                new PrCheckTriggerPolicy(), new PrCheckSummaryFormatter(),
                Clock.fixed(NOW, ZoneOffset.UTC), 3);
    }

    @Test
    void matchingEventCreatesQueuedRunThenPublishesSuccessfulGate() {
        PrCheckExecution execution = orchestrator.handle(event(
                "delivery-1", "pull_request", "synchronize", HEAD_A)).orElseThrow();

        assertThat(execution.status()).isEqualTo(PrCheckExecution.Status.RUNNING);
        assertThat(checks.created).singleElement().satisfies(command -> {
            assertThat(command.name()).isEqualTo("SpringAgentOps / regression");
            assertThat(command.headSha()).isEqualTo(HEAD_A);
            assertThat(command.status()).isEqualTo(CheckRunClient.Status.QUEUED);
            assertThat(command.externalId()).isEqualTo(execution.id().toString());
        });
        assertThat(evaluations.starts).singleElement().satisfies(command -> {
            assertThat(command.idempotencyKey()).isEqualTo(execution.id().toString());
            assertThat(command.allowCandidateSecrets()).isFalse();
        });

        evaluations.results.put(execution.evaluationRunId(),
                EvaluationCommandPort.Result.passed(
                        "baseline=91%; candidate=95%; success delta=+4%; cost delta=-2%; "
                                + "p95 latency delta=-8%",
                        "https://agentops.example/projects/project-a/runs/1"));
        PrCheckExecution completed = orchestrator.refresh(execution.id()).orElseThrow();

        assertThat(completed.conclusion()).isEqualTo(PrCheckExecution.Conclusion.SUCCESS);
        assertThat(checks.updated.getLast()).satisfies(command -> {
            assertThat(command.status()).isEqualTo(CheckRunClient.Status.COMPLETED);
            assertThat(command.conclusion()).isEqualTo(CheckRunClient.Conclusion.SUCCESS);
            assertThat(command.output().summary()).contains(
                    "baseline=91%", "candidate=95%", "Gate: PASSED");
        });
    }

    @Test
    void gateAndExecutionOutcomesMapWithoutMisreportingInfrastructureFailure() {
        assertConclusion(EvaluationCommandPort.Result.failed("regression", "https://report"),
                PrCheckExecution.Conclusion.FAILURE, "Gate: FAILED");
        assertConclusion(EvaluationCommandPort.Result.notEvaluated("missing metric", "https://report"),
                PrCheckExecution.Conclusion.NEUTRAL, "Gate: NOT_EVALUATED");
        assertConclusion(EvaluationCommandPort.Result.executionError("runner unavailable",
                        "https://report"),
                PrCheckExecution.Conclusion.NEUTRAL, "EXECUTION_ERROR");
        assertConclusion(EvaluationCommandPort.Result.timedOut("run timeout", "https://report"),
                PrCheckExecution.Conclusion.TIMED_OUT, "TIMED_OUT");
        assertThat(checks.updated.getLast().output().summary())
                .doesNotContainIgnoringCase("quality regression");
    }

    @Test
    void unavailableOrIncompleteChangedFilesPublishNeutralWithoutStartingEvaluation() {
        pullRequests.retryableFailures = 3;
        PrCheckExecution unavailable = orchestrator.handle(event(
                "delivery-files-api", "pull_request", "synchronize", HEAD_A)).orElseThrow();
        assertThat(unavailable.conclusion()).isEqualTo(PrCheckExecution.Conclusion.NEUTRAL);
        assertThat(checks.updated.getLast().output().summary())
                .contains("TRIGGER_NOT_EVALUATED");

        pullRequests.snapshot = new PullRequestClient.Snapshot(
                42, HEAD_B, "main", false, false,
                List.of("backend/src/App.java"), false);
        PrCheckExecution incomplete = orchestrator.handle(event(
                "delivery-files-truncated", "pull_request", "synchronize", HEAD_B)).orElseThrow();
        assertThat(incomplete.conclusion()).isEqualTo(PrCheckExecution.Conclusion.NEUTRAL);
        assertThat(evaluations.starts).isEmpty();
    }

    @Test
    void duplicateDeliveryAndHeadConvergeOnOneCheckAndEvaluation() {
        PrCheckExecution first = orchestrator.handle(event(
                "delivery-duplicate", "pull_request", "synchronize", HEAD_A)).orElseThrow();
        PrCheckExecution deliveryDuplicate = orchestrator.handle(event(
                "delivery-duplicate", "pull_request", "synchronize", HEAD_A)).orElseThrow();
        PrCheckExecution executionDuplicate = orchestrator.handle(event(
                "delivery-new", "pull_request", "synchronize", HEAD_A)).orElseThrow();

        assertThat(deliveryDuplicate.id()).isEqualTo(first.id());
        assertThat(executionDuplicate.id()).isEqualTo(first.id());
        assertThat(checks.created).hasSize(1);
        assertThat(evaluations.starts).hasSize(1);
    }

    @Test
    void newHeadSupersedesCheckAndCancelsOldEvaluationWithoutPublishingOldResult() {
        PrCheckExecution old = orchestrator.handle(event(
                "delivery-old", "pull_request", "synchronize", HEAD_A)).orElseThrow();
        pullRequests.snapshot = snapshot(HEAD_B, false);

        PrCheckExecution current = orchestrator.handle(event(
                "delivery-current", "pull_request", "synchronize", HEAD_B)).orElseThrow();

        assertThat(store.get(old.id()).orElseThrow().status())
                .isEqualTo(PrCheckExecution.Status.SUPERSEDED);
        assertThat(evaluations.cancelled).containsExactly(old.evaluationRunId());
        assertThat(checks.updated).anySatisfy(command -> {
            assertThat(command.checkRunId()).isEqualTo(old.checkRunId());
            assertThat(command.conclusion()).isEqualTo(CheckRunClient.Conclusion.CANCELLED);
            assertThat(command.output().summary()).contains("Superseded by " + HEAD_B);
        });
        evaluations.results.put(old.evaluationRunId(),
                EvaluationCommandPort.Result.failed("stale", "https://report"));
        assertThat(orchestrator.refresh(old.id()).orElseThrow().status())
                .isEqualTo(PrCheckExecution.Status.SUPERSEDED);
        assertThat(current.headSha()).isEqualTo(HEAD_B);
    }

    @Test
    void rerequestCreatesAuditableAttemptUsingSameSnapshots() {
        PrCheckExecution first = orchestrator.handle(event(
                "delivery-first", "pull_request", "synchronize", HEAD_A)).orElseThrow();

        PrCheckExecution rerun = orchestrator.handle(event(
                "delivery-rerequest", "check_run", "rerequested", HEAD_A)).orElseThrow();

        assertThat(rerun.id()).isNotEqualTo(first.id());
        assertThat(rerun.attempt()).isEqualTo(2);
        assertThat(rerun.configVersion()).isEqualTo(first.configVersion());
        assertThat(rerun.gateVersion()).isEqualTo(first.gateVersion());
        assertThat(checks.created).hasSize(2);
        assertThat(evaluations.starts).hasSize(2);
    }

    @Test
    void rerequestByCheckRunIdKeepsOriginalSnapshotAfterConfigurationChanges() {
        PrCheckExecution first = orchestrator.handle(event(
                "delivery-snapshot-first", "pull_request", "synchronize", HEAD_A)).orElseThrow();
        PrCheckConfiguration changed = new PrCheckConfiguration(
                configuration().id(), "project-a", "R_repo", configuration().suiteId(),
                "regression", "main", List.of("frontend/**"), List.of(),
                "next-baseline", configuration().gateId(), 9, true, 8);
        store.saveConfiguration(changed);

        PrCheckExecution rerun = orchestrator.handle(event(
                "delivery-snapshot-rerequest", "check_run", "rerequested",
                HEAD_A, first.checkRunId())).orElseThrow();

        assertThat(rerun.configVersion()).isEqualTo(7);
        assertThat(rerun.gateVersion()).isEqualTo(4);
        assertThat(rerun.baselineChannel()).isEqualTo("stable");
        assertThat(evaluations.starts.getLast()).satisfies(start -> {
            assertThat(start.baselineChannel()).isEqualTo("stable");
            assertThat(start.gateVersion()).isEqualTo(4);
        });
    }

    @Test
    void retryableGitHubFailureIsBoundedAndRecoveryResumesStoredIds() {
        pullRequests.retryableFailures = 2;
        PrCheckExecution execution = orchestrator.handle(event(
                "delivery-rate-limit", "pull_request", "synchronize", HEAD_A)).orElseThrow();
        assertThat(pullRequests.calls).isEqualTo(3);

        checks.failAfterCreateOnce = true;
        pullRequests.snapshot = snapshot(HEAD_B, false);
        PrCheckExecution recovered = orchestrator.handle(event(
                "delivery-crash", "pull_request", "synchronize", HEAD_B)).orElseThrow();
        PrCheckExecution replayed = orchestrator.handle(event(
                "delivery-crash", "pull_request", "synchronize", HEAD_B)).orElseThrow();
        assertThat(recovered.checkRunId()).isNotNull();
        assertThat(checks.distinctExternalIds()).hasSize(2);
        assertThat(execution.id()).isNotEqualTo(recovered.id());
        assertThat(replayed.id()).isEqualTo(recovered.id());
    }

    @Test
    void forkNeverReceivesCandidateSecretsAndSummaryIsSanitizedAndBounded() {
        pullRequests.snapshot = snapshot(HEAD_A, true);
        PrCheckExecution execution = orchestrator.handle(event(
                "delivery-fork", "pull_request", "opened", HEAD_A)).orElseThrow();
        assertThat(evaluations.starts.getFirst().allowCandidateSecrets()).isFalse();

        String unsafe = "<script>ghs_abcdefghijklmnopqrstuvwxyz0123456789</script>"
                + "x".repeat(80_000);
        List<String> failures = java.util.stream.IntStream.range(0, 20)
                .mapToObj(index -> "case-" + index + ": " + unsafe).toList();
        evaluations.results.put(execution.evaluationRunId(),
                EvaluationCommandPort.Result.failed(unsafe, "https://report", failures));
        orchestrator.refresh(execution.id());

        CheckRunClient.Output output = checks.updated.getLast().output();
        assertThat(output.summary().length()).isLessThanOrEqualTo(65_535);
        assertThat(output.summary()).doesNotContain("<script>", "ghs_");
        assertThat(output.summary()).contains("case-9").doesNotContain("case-10");
        assertThat(output.detailsUrl()).isEqualTo("https://report");
    }

    private void assertConclusion(EvaluationCommandPort.Result result,
                                  PrCheckExecution.Conclusion conclusion, String marker) {
        String delivery = "delivery-" + checks.created.size();
        pullRequests.snapshot = snapshot(checks.created.isEmpty() ? HEAD_A : HEAD_B, false);
        PrCheckExecution execution = orchestrator.handle(event(
                delivery, "check_run", "rerequested", pullRequests.snapshot.headSha()))
                .orElseThrow();
        evaluations.results.put(execution.evaluationRunId(), result);
        assertThat(orchestrator.refresh(execution.id()).orElseThrow().conclusion())
                .isEqualTo(conclusion);
        assertThat(checks.updated.getLast().output().summary()).contains(marker);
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

    private static PullRequestClient.Snapshot snapshot(String head, boolean fork) {
        return new PullRequestClient.Snapshot(
                42L, head, "main", false, fork,
                List.of("backend/src/App.java"), true);
    }

    private static GitHubEventAccepted event(
            String delivery, String event, String action, String head) {
        return event(delivery, event, action, head, null);
    }

    private static GitHubEventAccepted event(
            String delivery, String event, String action, String head, Long checkRunId) {
        return new GitHubEventAccepted("github.event-accepted.v1", delivery, event, action,
                991L, List.of(new GitHubEventAccepted.Repository(
                        "R_repo", 101L, "octo-org/repo")),
                42L, head, null, checkRunId, 7L, null, null, Map.of(), null, NOW);
    }

    private static final class StubPullRequests implements PullRequestClient {
        Snapshot snapshot;
        int retryableFailures;
        int calls;

        @Override
        public Snapshot get(String projectId, String repositoryNodeId,
                            String repositoryFullName, long pullRequestNumber) {
            calls++;
            if (retryableFailures-- > 0) {
                throw GitHubApiException.retryable(429, "rate limited");
            }
            return snapshot;
        }
    }

    private static final class StubChecks implements CheckRunClient {
        final List<Create> created = new ArrayList<>();
        final List<Update> updated = new ArrayList<>();
        final Map<String, Long> ids = new java.util.LinkedHashMap<>();
        boolean failAfterCreateOnce;

        @Override
        public long create(Create command) {
            created.add(command);
            long id = ids.computeIfAbsent(command.externalId(), key -> 500L + ids.size());
            if (failAfterCreateOnce) {
                failAfterCreateOnce = false;
                throw GitHubApiException.retryable(502, "connection reset after response");
            }
            return id;
        }

        @Override
        public void update(Update command) {
            updated.add(command);
        }

        List<String> distinctExternalIds() {
            return List.copyOf(ids.keySet());
        }
    }

    private static final class StubEvaluations implements EvaluationCommandPort {
        final List<Start> starts = new ArrayList<>();
        final List<UUID> cancelled = new ArrayList<>();
        final Map<UUID, Result> results = new java.util.HashMap<>();
        final Map<String, UUID> ids = new java.util.HashMap<>();

        @Override
        public UUID start(Start command) {
            starts.add(command);
            return ids.computeIfAbsent(command.idempotencyKey(), key -> UUID.randomUUID());
        }

        @Override
        public Result inspect(UUID evaluationRunId, PrCheckConfiguration configuration) {
            return results.getOrDefault(evaluationRunId, Result.running());
        }

        @Override
        public void cancel(String projectId, UUID evaluationRunId) {
            cancelled.add(evaluationRunId);
        }
    }
}
