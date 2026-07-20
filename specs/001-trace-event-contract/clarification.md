# Trace Event Contract 澄清记录

- Feature ID：`001-trace-event-contract`
- 状态：Proposed
- 更新日期：2026-07-20

本文件记录会影响契约或后续实现的决定。批准本 Feature 时，这些结论一并生效。

## 已形成结论

### Q-001：首个 Feature 是 Trace Ingestion 还是 Trace Event Contract？

**结论**：使用 `001-trace-event-contract`。本 Feature 只批准数据与 HTTP 契约；Starter 和 Ingestion 实现分别进入后续 Feature。

**理由**：先稳定生产者与消费者共享事实源，避免客户端、服务端和 UI 并行实现时出现模型漂移。

### Q-002：v0.1.0 是否直接提供原生 OTLP 入口？

**结论**：不提供。v1.0.0 事件契约使用 SpringAgentOps REST Batch，并定义 OpenTelemetry 映射。原生 OTLP 接收另行立项。

**理由**：OTLP 接入会引入 Collector/Protocol、信号转换和部署边界，超出首个纵向切片。

### Q-003：采用哪个 Schema 技术版本？

**结论**：OpenAPI 3.1.1，Schema dialect 使用 JSON Schema Draft 2020-12。

**理由**：OpenAPI 3.1 与 Draft 2020-12 的 Schema 模型一致，当前工具生态成熟；不为本 Feature 使用更新但尚未验证的 OpenAPI 3.2 特性。

### Q-004：Trace ID 和 Span ID 使用什么格式？

**结论**：使用 OpenTelemetry/W3C 兼容标识：Trace ID 为 16 字节、32 位小写十六进制；Span ID 为 8 字节、16 位小写十六进制；全零非法。

### Q-005：一个 Batch 是否能包含多个服务？

**结论**：不能。一个 Batch 共享一个 Resource。不同服务以不同请求上报相同 Trace ID，服务端在 Project 边界内聚合。

### Q-006：缺少父 Span 时是否拒绝子 Span？

**结论**：不拒绝。跨服务和乱序是正常情况，父关系暂存为 unresolved；父 Span 后续到达时完成关联。

### Q-007：如何判断 Trace 完成？

**结论**：Trace envelope 必须声明 `completion`：

- `IN_PROGRESS`：生产者仍可能上报该 Trace 的 Span；
- `COMPLETE`：拥有根操作的生产者已经观察到根操作结束。

只有包含 `rootSpanId` 且该 Span 已结束的 envelope 可以声明 `COMPLETE`。迟到 Span 仍可接受并重新聚合，但不会把完成状态倒退。长期缺少 COMPLETE 信号的 Trace 由后续 Ingestion/Trace Feature 通过可配置静默窗口标记为内部 `TIMED_OUT`；该窗口不属于线协议。

### Q-008：Span 能否增量更新？

**结论**：v1.0.0 只接受已经结束的 Span，`endedAt` 必填。Span 首次接受后不可变；重试必须完全相同，否则返回 `SPAN_CONFLICT`。

**理由**：不可变 Span 使幂等和并发语义可验证。流式/进行中 Span 更新留给后续契约版本。

### Q-009：请求级幂等如何定义？

**结论**：`Idempotency-Key` 在 Project 范围内唯一，绑定未压缩请求体的 SHA-256 和首次响应，至少保留 24 小时。相同 Key/Body 重放响应；相同 Key/不同 Body 返回 409。

GZIP 压缩字节不同但解压后的规范请求体相同，视为相同请求。JSON 的空白或属性顺序是否等价不由客户端依赖；实现可基于解析后 JCS 或保留的原始未压缩字节，但同一 SDK 重试必须复用完全相同的序列化负载。

### Q-010：Span 级幂等和冲突如何定义？

**结论**：业务键为 `(projectId, traceId, spanId)`。服务端对 Schema 校验后的规范 Span 计算摘要：摘要相同为 `DUPLICATE`，摘要不同为 `SPAN_CONFLICT`，首次接受值不被覆盖。

### Q-011：部分成功使用什么 HTTP 语义？

**结论**：

- `202 Accepted`：所有 Trace/Span 均为 ACCEPTED 或 DUPLICATE；
- `207 Multi-Status`：有效外壳中至少有一个 Trace/Span 被语义拒绝；
- `400`：JSON、Batch 外壳或 Schema Version 无法处理，未处理任何 Trace；
- `409`：请求级 Idempotency-Key 被不同 Body 重用；
- `413`：压缩或解压体积超过上限。

校验必须分两级：先验证可安全读取的 Batch 外壳，再逐 Trace/Span 验证。不得让框架在单个 item 无效时自动拒绝整个数组。

### Q-012：Content 如何表示？

**结论**：使用 `{state, mediaType?, value?}`：

- `NOT_CAPTURED` 禁止出现 `value`；
- `CAPTURED` 必须出现 `value`，空字符串或空对象是合法的已采集内容。

客户端脱敏不构成信任边界。任何 CAPTURED Content 均由服务端再次执行 Project 脱敏策略。

### Q-013：大 Content 存在哪里？

**结论**：线协议允许有限大小的内联 Content。服务端持久化通过 `ContentStore` 接口：Docker Compose 默认本地文件实现，可选 S3-compatible 实现。存储位置和对象引用不得暴露到公共事件契约。

### Q-014：如何处理 OpenTelemetry GenAI 语义约定仍处于 Development？

**结论**：核心 Trace 字段采用稳定 OTel Trace 概念；GenAI Attributes 通过显式映射表采用当前名称，例如 `gen_ai.operation.name`、`gen_ai.request.model`、`gen_ai.tool.name`。契约保存来源的 `semanticConventionVersion`（可用时），平台规范化层与线协议解耦。

不得盲目复制所有实验性字段；内容类属性仍受 opt-in 和脱敏约束。

### Q-015：未知 Attribute 如何处理？

**结论**：满足 `springagentops.`、OpenTelemetry 风格或厂商命名规则，且类型、数量和大小合法的未知 Attribute 被保留。未知核心字段被拒绝。Attributes 不能覆盖 `traceId`、`spanId`、时间、状态等核心语义。

### Q-016：MODEL/TOOL/RETRIEVAL Span 的最小属性是什么？

**结论**：

- MODEL：`gen_ai.operation.name`、`gen_ai.request.model`；
- TOOL：`gen_ai.operation.name=execute_tool`、`gen_ai.tool.name`；
- RETRIEVAL：`gen_ai.operation.name=retrieval`；
- AGENT：建议 `gen_ai.operation.name=invoke_agent`，但为兼容框架自定义 Agent 操作暂不强制 const；
- EVALUATOR/CUSTOM：无额外必填标准属性，SpringAgentOps 扩展使用命名空间。

### Q-017：Token 和费用如何表达？

**结论**：Token 使用 OTel GenAI Attributes，如 `gen_ai.usage.input_tokens` 与 `gen_ai.usage.output_tokens`。费用使用独立 `estimatedCost` 对象；无法计算时使用 `UNAVAILABLE` 和原因，禁止用金额 0 表示未知。

### Q-018：时间精度和时区如何处理？

**结论**：时间使用 RFC 3339 `date-time`，必须包含时区；客户端应发送 UTC `Z`。服务端接受合法偏移并规范化为 UTC，保留最高纳秒精度。结束时间不得早于开始时间。

### Q-019：错误信息是否可以包含原始异常？

**结论**：`error.type` 必填，`error.message` 可选并视为敏感内容，必须脱敏且限长。Stack trace 使用 Content 对象，默认 `NOT_CAPTURED`。

### Q-020：是否允许空 Trace 或空 Span 列表？

**结论**：不允许。每个 Batch 至少一个 Trace，每个 Trace 至少一个已结束 Span。Heartbeat、资源注册和客户端健康状态使用其他接口，不复用 Trace Ingestion。

## 标准依据

- [OpenTelemetry Tracing API](https://opentelemetry.io/docs/specs/otel/trace/api/)
- [OpenTelemetry GenAI Semantic Conventions](https://github.com/open-telemetry/semantic-conventions-genai)
- [OpenAPI Specification 3.1.1](https://spec.openapis.org/oas/v3.1.1.html)
- [JSON Schema Draft 2020-12](https://json-schema.org/draft/2020-12)

## 尚需批准而非澄清的问题

- ADR-0002 和 ADR-0003 当前仍为 Proposed；Contract Ready 前需由维护者接受或以替代 ADR 修改本计划。
- 具体 Ingestion 静默窗口、数据库规范化摘要算法和能力端点属于后续实现 Feature，不阻塞线协议批准。
