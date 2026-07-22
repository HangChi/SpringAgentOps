package io.springagentops.dataset;

import java.util.UUID;

/** Evaluation-owned reference check; keeps Dataset independent of Evaluation persistence. */
@FunctionalInterface
public interface DatasetVersionReferencePort {
    boolean isReferenced(String projectId, UUID versionId);
}
