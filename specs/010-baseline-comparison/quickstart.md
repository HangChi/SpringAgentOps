# Baseline Comparison Quick Start

前置条件：Suite 中已有两个使用相同 Dataset Version 的 `COMPLETED` Run。

```http
PUT /api/v1/projects/project-alpha/evaluation-suites/{suiteId}/baselines/main
Content-Type: application/json

{"runId":"{baselineRunId}","expectedVersion":0}
```

首次设置返回 `version: 1`。替换时传当前版本；旧版本返回 `409 BASELINE_VERSION_CONFLICT`。

```http
POST /api/v1/projects/project-alpha/evaluation-comparisons
Idempotency-Key: release-2026-07-22
Content-Type: application/json

{"suiteId":"{suiteId}","channel":"main","candidateRunId":"{candidateRunId}"}
```

响应包含六类 `metrics`、五组 `caseChanges`、两侧 `coverage`、`algorithmVersion` 和 `digest`。使用同一个幂等键及相同参数会返回同一 Comparison；不同参数返回 `409 IDEMPOTENCY_CONFLICT`。不同 Dataset Version 返回 `422 DATASET_VERSION_MISMATCH` 且不写入 Comparison。
