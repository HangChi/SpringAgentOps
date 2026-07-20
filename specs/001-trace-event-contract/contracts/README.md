# Trace Event Contract

本目录包含 `001-trace-event-contract` 的机器与人类可读契约。

## 文件

- `trace.schema.json`：请求模型唯一事实源，JSON Schema Draft 2020-12。
- `ingestion.openapi.yaml`：HTTP、鉴权、Header、状态码和响应，OpenAPI 3.1.1。
- `opentelemetry-mapping.md`：OpenTelemetry Trace/GenAI 与 SpringAgentOps 的映射。
- `test-vectors.json`：可移植的正向、Schema 负向和跨字段语义测试向量。
- `examples/`：请求和响应 fixtures。

## 版本

当前事件 Schema Version：`1.0.0`。

OpenAPI 的 `info.version` 与事件 `schemaVersion` 当前同步，但两者含义不同：前者描述 HTTP API 文档版本，后者决定请求负载的解析与兼容行为。

## 规范优先级

1. `trace.schema.json` 决定请求字段、类型、枚举和可由 JSON Schema 表达的限制；
2. `ingestion.openapi.yaml` 决定 HTTP 交互和响应；
3. `spec.md` 与 `clarification.md` 决定跨字段、幂等、部分成功、脱敏等语义约束；
4. `opentelemetry-mapping.md` 决定标准字段的规范化映射。

如发现不一致，Contract Ready 必须失败，并先修正规范，不允许由实现自行选择。

## JSON Schema 之外的语义校验

以下规则需要应用级 validator：

- `endedAt >= startedAt`；
- Batch Span 总数不超过 5000；
- Batch Content 序列化总量不超过 1 MiB，单 Content 不超过 64 KiB；
- Trace 内 Span ID 唯一；
- COMPLETE 的 `rootSpanId` 必须出现在当前 `spans`；
- `parentSpanId != spanId`；
- 相同业务键的规范 Span digest 必须一致；
- Resource Attributes 不得携带按大小写归一后的敏感凭据名；
- RFC 3339 时间必须包含时区并规范化为 UTC。

## 校验要求

CI 必须：

1. 解析所有 JSON/YAML；
2. 用 Draft 2020-12 metaschema 校验 `trace.schema.json`；
3. 解析 OpenAPI 3.1.1 并解析外部 `$ref`；
4. 用 `$defs.TraceBatch` 校验有效请求 fixture；
5. 用 OpenAPI response schema 校验响应 fixture；
6. 对故意无效 fixtures 断言预期 code/path；
7. 运行跨字段语义 validator 测试。

统一入口：

```text
python tools/contract-validation/validate_contracts.py
```

安装与验证范围见 [Contract Validation](../../../tools/contract-validation/README.md)。GitHub Actions 会在相关规格、校验工具或 Markdown 变化时自动执行同一入口。
