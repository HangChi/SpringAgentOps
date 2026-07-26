# API、Schema 与 SDK Reference

OpenAPI 和 JSON Schema 是公共契约事实源；本页只提供导航，不复制字段定义。

| 能力 | 事实源 |
| --- | --- |
| Trace Batch / Ingestion | [OpenAPI](../../specs/001-trace-event-contract/contracts/ingestion.openapi.yaml) · [Trace Schema](../../specs/001-trace-event-contract/contracts/trace.schema.json) |
| Trace Query | [OpenAPI](../../specs/005-trace-query-api/contracts/trace-query.openapi.yaml) |
| Dataset | [OpenAPI](../../specs/007-dataset-management/contracts/dataset.openapi.yaml) · [Test Case Schema](../../specs/007-dataset-management/contracts/test-case.schema.json) |
| Evaluation | [OpenAPI](../../specs/008-evaluation-runner/contracts/evaluation-runner.openapi.yaml) · [Run Schema](../../specs/008-evaluation-runner/contracts/evaluation-run.schema.json) |
| Evaluator | [Definition](../../specs/009-built-in-evaluators/contracts/evaluator-definition.schema.json) · [Result](../../specs/009-built-in-evaluators/contracts/evaluator-result.schema.json) |
| Baseline | [OpenAPI](../../specs/010-baseline-comparison/contracts/baseline-comparison.openapi.yaml) |
| Quality Gate | [OpenAPI](../../specs/011-quality-gate/contracts/quality-gate.openapi.yaml) |
| GitHub App | [OpenAPI](../../specs/012-github-app/contracts/github-app.openapi.yaml) |
| PR Check | [Check Run contract](../../specs/013-pr-check-run/contracts/check-run.md) |

Java SDK 模块：

- `spring-agentops-sdk-core`：框架无关队列、批处理、传输与脱敏 API。
- `spring-agentops-spring-ai`：Spring AI Observation Handler。
- `spring-agentops-spring-boot-starter`：自动配置和 `springagentops.*` 配置元数据。

当前开发坐标是 `io.springagentops:*:0.0.1-SNAPSHOT`，尚未发布到 Maven Central。SDK 公共签名由
`PublicApiSignatureTest` 固定，Spring AI 兼容范围见[兼容策略](compatibility.md)。
