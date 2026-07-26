package io.springagentops.github;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class InMemoryPrCheckStore implements PrCheckStore {
    private final Map<String, PrCheckConfiguration> configurations = new LinkedHashMap<>();
    private final Map<UUID, PrCheckExecution> executions = new LinkedHashMap<>();
    private final Map<String, UUID> deliveries = new LinkedHashMap<>();

    @Override
    public synchronized void saveConfiguration(PrCheckConfiguration configuration) {
        configurations.put(configuration.repositoryNodeId(), configuration);
    }

    @Override
    public synchronized Optional<PrCheckConfiguration> configuration(String repositoryNodeId) {
        return Optional.ofNullable(configurations.get(repositoryNodeId));
    }

    @Override
    public synchronized Reservation reserve(
            PrCheckConfiguration configuration, String deliveryId, String repositoryFullName,
            long pullRequestNumber, String headSha, boolean rerequest, Instant now) {
        UUID delivered = deliveries.get(deliveryId);
        if (delivered != null) return new Reservation(executions.get(delivered), false);
        if (!rerequest) {
            Optional<PrCheckExecution> existing = executions.values().stream()
                    .filter(item -> item.repositoryNodeId().equals(configuration.repositoryNodeId()))
                    .filter(item -> item.pullRequestNumber() == pullRequestNumber)
                    .filter(item -> item.headSha().equals(headSha))
                    .filter(item -> item.suiteId().equals(configuration.suiteId()))
                    .filter(item -> item.configVersion() == configuration.version())
                    .filter(item -> item.attempt() == 1)
                    .findFirst();
            if (existing.isPresent()) {
                deliveries.put(deliveryId, existing.get().id());
                return new Reservation(existing.get(), false);
            }
        }
        int attempt = rerequest
                ? executions.values().stream()
                .filter(item -> item.repositoryNodeId().equals(configuration.repositoryNodeId()))
                .filter(item -> item.pullRequestNumber() == pullRequestNumber)
                .filter(item -> item.headSha().equals(headSha))
                .filter(item -> item.suiteId().equals(configuration.suiteId()))
                .mapToInt(PrCheckExecution::attempt).max().orElse(0) + 1
                : 1;
        UUID id = UUID.randomUUID();
        PrCheckExecution execution = new PrCheckExecution(
                id, configuration.id(), configuration.projectId(),
                configuration.repositoryNodeId(), repositoryFullName, pullRequestNumber, headSha,
                configuration.suiteId(), configuration.suiteName(),
                configuration.baselineChannel(), configuration.version(),
                configuration.gateId(), configuration.gateVersion(), attempt,
                PrCheckExecution.Status.RECEIVED, null, null, null, null, now, now);
        executions.put(id, execution);
        deliveries.put(deliveryId, id);
        return new Reservation(execution, true);
    }

    @Override
    public synchronized Optional<PrCheckExecution> get(UUID executionId) {
        return Optional.ofNullable(executions.get(executionId));
    }

    @Override
    public synchronized Optional<PrCheckExecution> findByCheckRunId(long checkRunId) {
        return executions.values().stream()
                .filter(item -> item.checkRunId() != null && item.checkRunId() == checkRunId)
                .findFirst();
    }

    @Override
    public synchronized List<PrCheckExecution> active(
            String repositoryNodeId, long pullRequestNumber, UUID suiteId) {
        List<PrCheckExecution> result = new ArrayList<>();
        executions.values().stream()
                .filter(item -> item.repositoryNodeId().equals(repositoryNodeId))
                .filter(item -> item.pullRequestNumber() == pullRequestNumber)
                .filter(item -> item.suiteId().equals(suiteId))
                .filter(item -> item.status() == PrCheckExecution.Status.RECEIVED
                        || item.status() == PrCheckExecution.Status.QUEUED
                        || item.status() == PrCheckExecution.Status.RUNNING)
                .forEach(result::add);
        return List.copyOf(result);
    }

    @Override
    public synchronized List<PrCheckExecution> claimRecoverable(
            int limit, Instant now, Instant leaseUntil) {
        return executions.values().stream()
                .filter(item -> item.status() == PrCheckExecution.Status.QUEUED
                        || item.status() == PrCheckExecution.Status.RUNNING)
                .limit(limit).toList();
    }

    @Override
    public synchronized void save(PrCheckExecution execution) {
        executions.put(execution.id(), execution);
    }
}
