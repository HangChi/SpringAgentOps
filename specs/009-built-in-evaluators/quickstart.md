# Built-in Evaluators Quick Start

前置条件：MySQL 已执行 Flyway V1–V6，Dataset Version 已发布，宿主应用已按 008 配置 `EvaluationProjectAuthorizer` 和 Agent 访问能力。

创建 Suite 时可在 `evaluators` 中声明版本化定义。`id` 在 Suite 内唯一，`version` 当前为 `1.0.0`，`enabled=false` 的定义会保留在快照中但不会执行。例如：

```json
{
  "name": "release-gate",
  "datasetVersionId": "00000000-0000-0000-0000-000000000001",
  "endpoint": "https://agent.example/invoke",
  "evaluatorRefs": [],
  "evaluators": [
    {"id":"exact","type":"EXACT_MATCH","version":"1.0.0","enabled":true,"config":{}},
    {"id":"latency","type":"MAX_LATENCY","version":"1.0.0","enabled":true,"config":{"maximumMs":250}},
    {"id":"tokens","type":"MAX_TOKEN_USAGE","version":"1.0.0","enabled":true,"config":{"maximum":1000,"dimension":"TOTAL"}}
  ]
}
```

支持 `EXACT_MATCH`、`CONTAINS`、`REGEX_MATCH`、`JSON_SCHEMA`、`TOOL_CALLED`、`TOOL_SEQUENCE`、`MAX_LATENCY`、`MAX_TOKEN_USAGE` 和 `MAX_ESTIMATED_COST`。阈值采用包含边界（实际值 `<=` 上限即 PASS）；缺失必要观测数据返回 ERROR；成本不做隐式换汇。

每个结果包含 `PASS/FAIL/ERROR`、布尔 score、稳定 reason code、受限 details、type/version 和 SHA-256 config digest。Suite 更新不会改写已经创建的 Run 快照。

验证命令：

```bash
./mvnw test
```

核心验证位于 `BuiltIn*EvaluatorTest`、`EvaluatorRegistryTest`、`BuiltInEvaluatorContractTest`、`HttpAgentClientWireMockTest` 和 `MysqlEvaluationRunnerIntegrationTest`。
