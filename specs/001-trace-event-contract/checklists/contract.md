# Contract Ready Checklist

- Feature：`001-trace-event-contract`
- Gate 状态：Passed（2026-07-21）

- [x] OpenAPI 使用 3.1.1 并声明 Draft 2020-12 dialect。
- [x] OpenAPI 请求体外部引用唯一 JSON Schema。
- [x] Schema 定义 TraceBatch、Resource、Trace、Span、Event、Link、Content、Error 和 Cost。
- [x] 核心对象拒绝未知字段，Attributes 提供受限扩展点。
- [x] MODEL、TOOL、RETRIEVAL 和 Content/Cost 条件规则已表达。
- [x] API Key、Idempotency-Key、GZIP 和所有规定状态码已定义。
- [x] 202/207 结果包含 Trace 与 Span 级状态和 JSON Pointer 错误。
- [x] OpenTelemetry 核心与 GenAI 映射已记录，内容型属性不会绕过 Content 策略。
- [x] 有效请求、成功响应、部分响应和 409 示例已提供。
- [x] JSON Schema 通过 Draft 2020-12 metaschema 校验。
- [x] 有效请求示例通过 `$defs.TraceBatch` 校验。
- [x] OpenAPI 解析、lint 和外部 `$ref` 校验通过。
- [x] 所有响应示例通过对应 response schema 校验。
- [x] 负向 fixtures 覆盖 pattern、format、required、limit、conditional、Attribute 类型和 unknown fields。
- [x] 维护者批准 Contract Ready。

## 当前验证证据

2026-07-21 使用 Python 3.12、jsonschema 4.26.0、openapi-spec-validator 0.9.0 和 PyYAML 6.0.3 完成：

- Draft 2020-12 metaschema：PASS；
- 有效 TraceBatch fixture（含 format checker）：PASS；
- 1 个未知 namespaced Attribute 正向扩展用例：PASS；
- 16 个 Schema 负例及预期 keyword/path：PASS；
- 9 个语义负例及预期 code/path：PASS；
- OpenAPI 3.1.1 lint、外部 `$ref`、安全方案、必需 Header 和规定 response 集合：PASS；
- accepted/partial/idempotency response fixtures：PASS；
- GitHub Actions 工作流自检：PASS；
- 8 个 JSON/YAML 文件解析：PASS；
- 49 个 Markdown 本地链接：PASS。

统一入口：`python tools/contract-validation/validate_contracts.py`。依赖已精确锁定，GitHub Actions 对相关规格、工具与文档变更执行同一入口。
