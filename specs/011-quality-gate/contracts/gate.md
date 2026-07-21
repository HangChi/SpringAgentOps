# Quality Gate Contract

`GateVersion {id,projectId,name,version,enabled,rules[]}`；规则 `{id,type,threshold,missingPolicy,minCoverage?,caseIds?/evaluatorSelector?}`。

`GateResult {status,gateVersionId,comparisonDigest,ruleResults[],evaluatedAt,resultDigest}`；rule status PASS/FAIL/NOT_EVALUATED。稳定 code：THRESHOLD_MET、THRESHOLD_EXCEEDED、METRIC_UNAVAILABLE、COVERAGE_INSUFFICIENT、CORE_CASE_FAILED、SECURITY_FAILED、DISABLED。
