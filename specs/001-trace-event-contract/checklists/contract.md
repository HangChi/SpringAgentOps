# Contract Ready Checklist

- Feature：`001-trace-event-contract`
- Gate 状态：Pending automated validation and approval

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
- [ ] OpenAPI 解析、lint 和外部 `$ref` 校验通过。
- [x] 所有响应示例通过对应 response schema 校验。
- [ ] 负向 fixtures 覆盖 pattern、required、limit、conditional 和 unknown fields。
- [ ] 维护者批准 Contract Ready。

## 当前验证证据

2026-07-20 使用 Python 3.12、jsonschema 4.19.2 和 PyYAML 6.0.1 完成：

- Draft 2020-12 metaschema：PASS；
- 有效 TraceBatch fixture（含 format checker）：PASS；
- 时间、root membership、重复 Span ID、parent self-reference 和 Content 大小 smoke check：PASS；
- OpenAPI YAML 解析、版本、路径、外部 ref 路径和规定 response 集合：PASS；
- accepted/partial/idempotency response fixtures：PASS；
- 8 个内存负向 smoke case：PASS。

完整 OpenAPI lint/引用解析、持久化负向 fixtures 和 CI 命令仍未完成，因此 Gate 保持 Pending。
