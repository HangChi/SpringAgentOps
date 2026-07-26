package io.springagentops.github;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PrCheckStore {
    void saveConfiguration(PrCheckConfiguration configuration);
    Optional<PrCheckConfiguration> configuration(String repositoryNodeId);
    Reservation reserve(PrCheckConfiguration configuration, String deliveryId,
                        String repositoryFullName, long pullRequestNumber, String headSha,
                        boolean rerequest, Instant now);
    Optional<PrCheckExecution> get(UUID executionId);
    Optional<PrCheckExecution> findByCheckRunId(long checkRunId);
    List<PrCheckExecution> active(String repositoryNodeId, long pullRequestNumber, UUID suiteId);
    List<PrCheckExecution> claimRecoverable(int limit, Instant now, Instant leaseUntil);
    void save(PrCheckExecution execution);

    record Reservation(PrCheckExecution execution, boolean created) { }
}
