package io.springagentops.github;

import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

public final class PrCheckOrchestrator {
    private static final Set<String> REQUIRED_PERMISSIONS =
            Set.of("pull_requests:read", "checks:write");

    private final PrCheckStore store;
    private final PullRequestClient pullRequests;
    private final CheckRunClient checks;
    private final EvaluationCommandPort evaluations;
    private final PrCheckTriggerPolicy triggerPolicy;
    private final PrCheckSummaryFormatter summaries;
    private final Clock clock;
    private final int githubAttempts;

    public PrCheckOrchestrator(
            PrCheckStore store, PullRequestClient pullRequests, CheckRunClient checks,
            EvaluationCommandPort evaluations, PrCheckTriggerPolicy triggerPolicy,
            PrCheckSummaryFormatter summaries, Clock clock, int githubAttempts) {
        this.store = store;
        this.pullRequests = pullRequests;
        this.checks = checks;
        this.evaluations = evaluations;
        this.triggerPolicy = triggerPolicy;
        this.summaries = summaries;
        this.clock = clock;
        if (githubAttempts < 1 || githubAttempts > 10) {
            throw new IllegalArgumentException("githubAttempts must be between 1 and 10");
        }
        this.githubAttempts = githubAttempts;
    }

    public Optional<PrCheckExecution> handle(GitHubEventAccepted event) {
        if (event == null || event.repositories().size() != 1
                || event.pullRequestNumber() == null
                || !(event.event().equals("pull_request") || event.event().equals("check_run"))) {
            return Optional.empty();
        }
        boolean rerequest = event.event().equals("check_run")
                && event.action().equals("rerequested");
        if (!rerequest && !Set.of("opened", "reopened", "synchronize",
                "ready_for_review").contains(event.action())) {
            return Optional.empty();
        }
        GitHubEventAccepted.Repository repository = event.repositories().getFirst();
        PrCheckConfiguration configuration =
                store.configuration(repository.nodeId()).orElse(null);
        if (configuration == null || !configuration.enabled()) return Optional.empty();
        if (rerequest && event.checkRunId() != null) {
            PrCheckExecution original =
                    store.findByCheckRunId(event.checkRunId()).orElse(null);
            if (original != null
                    && original.repositoryNodeId().equals(repository.nodeId())
                    && original.pullRequestNumber() == event.pullRequestNumber()
                    && original.headSha().equals(event.headSha())) {
                PrCheckConfiguration snapshot = snapshot(original, configuration);
                PrCheckStore.Reservation reservation = store.reserve(
                        snapshot, event.deliveryId(), repository.fullName(),
                        event.pullRequestNumber(), original.headSha(), true, clock.instant());
                PrCheckExecution execution = reservation.execution();
                if (!reservation.created()
                        && execution.status() != PrCheckExecution.Status.RECEIVED
                        && execution.status() != PrCheckExecution.Status.QUEUED) {
                    return Optional.of(execution);
                }
                supersedeOlder(execution, true);
                try {
                    return Optional.of(startOrResume(execution, snapshot));
                } catch (GitHubApiException unavailable) {
                    return Optional.empty();
                }
            }
        }

        PullRequestClient.Snapshot pullRequest;
        try {
            pullRequest = retry(() -> pullRequests.get(
                    configuration.projectId(), repository.nodeId(), repository.fullName(),
                    event.pullRequestNumber()));
        } catch (GitHubApiException unavailable) {
            if (event.headSha() == null) return Optional.empty();
            PrCheckStore.Reservation reservation = store.reserve(
                    configuration, event.deliveryId(), repository.fullName(),
                    event.pullRequestNumber(), event.headSha(), rerequest, clock.instant());
            PrCheckExecution execution = reservation.execution();
            if (!reservation.created()
                    && execution.status() == PrCheckExecution.Status.COMPLETED) {
                return Optional.of(execution);
            }
            supersedeOlder(execution, rerequest);
            return completeWithoutEvaluation(execution, "TRIGGER_NOT_EVALUATED");
        }
        if (event.headSha() != null && !event.headSha().equals(pullRequest.headSha())) {
            return Optional.empty();
        }
        String policyAction = rerequest ? "synchronize" : event.action();
        PrCheckTriggerPolicy.Decision decision = triggerPolicy.evaluate(configuration,
                new PrCheckTriggerPolicy.Request(policyAction, pullRequest.draft(),
                        pullRequest.baseBranch(), pullRequest.changedPaths(),
                        pullRequest.filesComplete(), pullRequest.fork(), REQUIRED_PERMISSIONS));
        if (decision.outcome() == PrCheckTriggerPolicy.Outcome.SKIP) return Optional.empty();

        PrCheckStore.Reservation reservation = store.reserve(configuration, event.deliveryId(),
                repository.fullName(), event.pullRequestNumber(), pullRequest.headSha(),
                rerequest, clock.instant());
        PrCheckExecution execution = reservation.execution();
        if (!reservation.created() && execution.status() != PrCheckExecution.Status.RECEIVED
                && execution.status() != PrCheckExecution.Status.QUEUED) {
            return Optional.of(execution);
        }

        supersedeOlder(execution, rerequest);
        if (decision.outcome() == PrCheckTriggerPolicy.Outcome.NOT_EVALUATED) {
            return completeWithoutEvaluation(execution, decision.reason());
        }
        try {
            return Optional.of(startOrResume(execution, configuration));
        } catch (GitHubApiException unavailable) {
            return Optional.empty();
        }
    }

    public Optional<PrCheckExecution> refresh(UUID executionId) {
        PrCheckExecution execution = store.get(executionId).orElse(null);
        if (execution == null || terminal(execution.status())) return Optional.ofNullable(execution);
        if (execution.evaluationRunId() == null) return Optional.of(execution);
        EvaluationCommandPort.Result result;
        try {
            PrCheckConfiguration current =
                    store.configuration(execution.repositoryNodeId()).orElseThrow();
            result = evaluations.inspect(
                    execution.evaluationRunId(), snapshot(execution, current));
        } catch (RuntimeException failure) {
            result = EvaluationCommandPort.Result.executionError(
                    "Evaluation infrastructure unavailable", null);
        }
        if (result.state() == EvaluationCommandPort.State.RUNNING) return Optional.of(execution);
        CheckRunClient.Conclusion githubConclusion = switch (result.state()) {
            case PASSED -> CheckRunClient.Conclusion.SUCCESS;
            case FAILED -> CheckRunClient.Conclusion.FAILURE;
            case NOT_EVALUATED, EXECUTION_ERROR -> CheckRunClient.Conclusion.NEUTRAL;
            case TIMED_OUT -> CheckRunClient.Conclusion.TIMED_OUT;
            case RUNNING -> throw new IllegalStateException("running result cannot complete");
        };
        PrCheckExecution.Conclusion conclusion = switch (githubConclusion) {
            case SUCCESS -> PrCheckExecution.Conclusion.SUCCESS;
            case FAILURE -> PrCheckExecution.Conclusion.FAILURE;
            case NEUTRAL -> PrCheckExecution.Conclusion.NEUTRAL;
            case CANCELLED -> PrCheckExecution.Conclusion.CANCELLED;
            case TIMED_OUT -> PrCheckExecution.Conclusion.TIMED_OUT;
        };
        CheckRunClient.Output output = summaries.completed(result);
        retryVoid(() -> checks.update(new CheckRunClient.Update(
                execution.projectId(), execution.repositoryNodeId(),
                execution.repositoryFullName(), execution.checkRunId(),
                CheckRunClient.Status.COMPLETED, githubConclusion, output)));
        PrCheckExecution completed =
                execution.completed(conclusion, result.state().name(), clock.instant());
        store.save(completed);
        return Optional.of(completed);
    }

    private PrCheckExecution startOrResume(
            PrCheckExecution initial, PrCheckConfiguration configuration) {
        PrCheckExecution execution = initial;
        if (execution.checkRunId() == null) {
            CheckRunClient.Output output = summaries.message(
                    "SpringAgentOps evaluation queued",
                    "Evaluation attempt " + execution.attempt() + " is queued.", null);
            PrCheckExecution queued = execution;
            long checkRunId = retry(() -> checks.create(new CheckRunClient.Create(
                    queued.projectId(), queued.repositoryNodeId(),
                    queued.repositoryFullName(), "SpringAgentOps / " + queued.suiteName(),
                    queued.headSha(), queued.id().toString(),
                    CheckRunClient.Status.QUEUED, output)));
            execution = execution.withCheckRun(checkRunId, clock.instant());
            store.save(execution);
        }
        if (execution.evaluationRunId() == null) {
            UUID evaluationId = evaluations.start(new EvaluationCommandPort.Start(
                    execution.projectId(), execution.suiteId(), execution.headSha(),
                    configuration.baselineChannel(), execution.gateId(), execution.gateVersion(),
                    execution.id().toString(), false));
            execution = execution.withEvaluation(evaluationId, clock.instant());
            store.save(execution);
        }
        CheckRunClient.Output running = summaries.message(
                "SpringAgentOps evaluation running",
                "Evaluation attempt " + execution.attempt() + " is in progress.", null);
        PrCheckExecution current = execution;
        retryVoid(() -> checks.update(new CheckRunClient.Update(
                current.projectId(), current.repositoryNodeId(), current.repositoryFullName(),
                current.checkRunId(), CheckRunClient.Status.IN_PROGRESS, null, running)));
        return execution;
    }

    private void supersedeOlder(PrCheckExecution current, boolean rerequest) {
        for (PrCheckExecution old : store.active(
                current.repositoryNodeId(), current.pullRequestNumber(), current.suiteId())) {
            if (old.id().equals(current.id())) continue;
            if (old.headSha().equals(current.headSha()) && !rerequest) continue;
            if (old.evaluationRunId() != null) {
                evaluations.cancel(old.projectId(), old.evaluationRunId());
            }
            if (old.checkRunId() != null) {
                CheckRunClient.Output output = summaries.message(
                        "SpringAgentOps evaluation superseded",
                        "Superseded by " + current.headSha(), null);
                retryVoid(() -> checks.update(new CheckRunClient.Update(
                        old.projectId(), old.repositoryNodeId(), old.repositoryFullName(),
                        old.checkRunId(), CheckRunClient.Status.COMPLETED,
                        CheckRunClient.Conclusion.CANCELLED, output)));
            }
            store.save(old.superseded(clock.instant()));
        }
    }

    private Optional<PrCheckExecution> completeWithoutEvaluation(
            PrCheckExecution initial, String reason) {
        try {
            PrCheckExecution execution = initial;
            if (execution.checkRunId() == null) {
                CheckRunClient.Output output = summaries.message(
                        "SpringAgentOps trigger not evaluated", reason, null);
                PrCheckExecution pending = execution;
                long id = retry(() -> checks.create(new CheckRunClient.Create(
                        pending.projectId(), pending.repositoryNodeId(),
                        pending.repositoryFullName(), "SpringAgentOps / " + pending.suiteName(),
                        pending.headSha(), pending.id().toString(),
                        CheckRunClient.Status.COMPLETED, output)));
                execution = execution.withCheckRun(id, clock.instant());
            }
            CheckRunClient.Output output = summaries.message(
                    "SpringAgentOps trigger not evaluated", reason, null);
            PrCheckExecution current = execution;
            retryVoid(() -> checks.update(new CheckRunClient.Update(
                    current.projectId(), current.repositoryNodeId(),
                    current.repositoryFullName(), current.checkRunId(),
                    CheckRunClient.Status.COMPLETED, CheckRunClient.Conclusion.NEUTRAL, output)));
            PrCheckExecution completed = execution.completed(
                    PrCheckExecution.Conclusion.NEUTRAL, reason, clock.instant());
            store.save(completed);
            return Optional.of(completed);
        } catch (GitHubApiException unavailable) {
            return Optional.empty();
        }
    }

    private <T> T retry(Supplier<T> operation) {
        GitHubApiException last = null;
        for (int attempt = 1; attempt <= githubAttempts; attempt++) {
            try {
                return operation.get();
            } catch (GitHubApiException failure) {
                last = failure;
                if (!failure.retryable()) throw failure;
            }
        }
        throw last;
    }

    private void retryVoid(Runnable operation) {
        retry(() -> {
            operation.run();
            return null;
        });
    }

    private static boolean terminal(PrCheckExecution.Status status) {
        return status == PrCheckExecution.Status.COMPLETED
                || status == PrCheckExecution.Status.SKIPPED
                || status == PrCheckExecution.Status.SUPERSEDED
                || status == PrCheckExecution.Status.ERROR;
    }

    private static PrCheckConfiguration snapshot(
            PrCheckExecution execution, PrCheckConfiguration current) {
        return new PrCheckConfiguration(
                execution.configurationId(), execution.projectId(),
                execution.repositoryNodeId(), execution.suiteId(), execution.suiteName(),
                current.baseBranch(), current.includePaths(), current.excludePaths(),
                execution.baselineChannel(), execution.gateId(), execution.gateVersion(),
                true, execution.configVersion());
    }
}
