# Evaluation Runner 追踪矩阵

| Requirements | Tasks/tests |
|---|---|
| FR-ER-001/002 | `MysqlEvaluationRunnerIntegrationTest.runSnapshotIsImmutableCreationIsIdempotentAndCaseFailuresStayIsolated`、`JdbcDatasetSnapshotPort` |
| FR-ER-003–008 | `MysqlEvaluationRunnerIntegrationTest` 的 error isolation、lease recovery、cancellation、progress invariant 场景；`JdbcEvaluationWorker` attempt-key 条件完成 |
| FR-ER-009、NFR-SEC | `EvaluationEndpointPolicyTest`、`HttpAgentClientWireMockTest`、默认拒绝 `EvaluationProjectAuthorizer`、无 payload/secret audit 测试 |
| FR-ER-010 | `suiteRejectsUnsafeEndpointAndLimitsAboveHardCaps`、`budgetViolationBecomesAStableCaseError`、HTTP response limit 测试 |
| NFR-REL/TEST | Testcontainers MySQL 并发/租约恢复测试、WireMock Agent 合约测试、`EvaluationArchitectureTest` |
| API/Contract | `evaluation-runner.openapi.yaml`、`evaluation-run.schema.json`、`EvaluationGeneratedClientSmokeTest` |
