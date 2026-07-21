# Baseline Comparison Contract

`Baseline {projectId,suiteId,channel,runId,version,updatedAt}`。

`Comparison {baselineRunId,candidateRunId,datasetVersionId,algorithmVersion,metrics,caseChanges,coverage,digest}`。每个 metric：`baseline?`, `candidate?`, `absoluteDelta?`, `relativeDelta?`, `sampleCount`, `availabilityReason?`。

错误 code：BASELINE_NOT_FOUND、RUN_NOT_COMPLETED、DATASET_VERSION_MISMATCH、CURRENCY_MISMATCH、BASELINE_VERSION_CONFLICT、PROJECT_SCOPE_MISMATCH。
