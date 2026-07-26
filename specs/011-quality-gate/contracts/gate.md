# Quality Gate Contract

机器契约：

- [`quality-gate.openapi.yaml`](quality-gate.openapi.yaml)：创建、读取、更新、版本读取/激活、执行与历史结果查询。
- [`gate-version.schema.json`](gate-version.schema.json)：immutable GateVersion 与六类封闭 rule schema。
- [`gate-result.schema.json`](gate-result.schema.json)：immutable GateEvaluation 与逐规则解释。
- [`quality-gate-event.schema.json`](quality-gate-event.schema.json)：不含 Case/阈值/实际值的安全摘要事件。

`GateVersion {id,gateId,projectId,name,version,enabled,rules[],createdAt}`；规则
`{id,type,threshold?,missingPolicy,minCoverage?,caseIds?,evaluatorSelector?}`。

`GateEvaluation {id,projectId,gateId,gateVersionId,gateVersion,comparisonId,comparisonDigest,status,
ruleResults[],evaluatedAt,resultDigest}`；rule status 为 `PASSED/FAILED/NOT_EVALUATED`。稳定 code：
`THRESHOLD_MET`、`THRESHOLD_EXCEEDED`、`METRIC_UNAVAILABLE`、`COVERAGE_INSUFFICIENT`、
`CORE_CASE_FAILED`、`SECURITY_FAILED`、`DISABLED`。
