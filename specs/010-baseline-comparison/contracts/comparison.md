# Baseline Comparison Contract

`Baseline` 包含 `projectId`、`suiteId`、`channel`、`runId`、`version`、`updatedAt`。

`Comparison` 包含不可变的 baseline/candidate Run ID、Dataset Version ID、算法版本、结果、SHA-256 digest 和创建时间。每个 Metric 均显式包含两侧值、绝对/相对差值、两侧样本数、单位和不可用原因。

机器契约：

- `baseline-comparison.openapi.yaml`：set/get baseline、create/get comparison。
- `comparison-result.schema.json`：持久化 Comparison 及六类 Metric、Case changes、Coverage。

主要错误码：`BASELINE_NOT_FOUND`、`RUN_NOT_COMPLETED`、`DATASET_VERSION_MISMATCH`、`BASELINE_VERSION_CONFLICT`、`IDEMPOTENCY_CONFLICT`、`PROJECT_SCOPE_MISMATCH`。
