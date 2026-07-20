# OpenTelemetry 映射

- Feature ID：`001-trace-event-contract`
- 状态：Accepted
- 核对日期：2026-07-21

## 1. 兼容策略

SpringAgentOps 使用 OpenTelemetry 的稳定 Trace 概念作为核心模型，并映射仍处于 Development 的 GenAI 语义约定。线协议不等同于 OTLP，也不保证无条件透传全部 Resource、Event 或 Attribute。

客户端应在 `source.semanticConventionVersion` 中声明生成字段时采用的语义约定版本（如可用）。服务端规范化器按明确映射处理，不根据字段名称猜测未知核心语义。

参考：

- [OpenTelemetry Tracing API](https://opentelemetry.io/docs/specs/otel/trace/api/)
- [OpenTelemetry GenAI Semantic Conventions](https://github.com/open-telemetry/semantic-conventions-genai)
- [GenAI spans](https://github.com/open-telemetry/semantic-conventions-genai/blob/main/docs/gen-ai/gen-ai-spans.md)

## 2. Resource 映射

| SpringAgentOps | OpenTelemetry | 方向 | 说明 |
|---|---|---|---|
| `resource.serviceName` | `service.name` | 双向 | 必填；不能在 attributes 重复 |
| `resource.serviceNamespace` | `service.namespace` | 双向 | 可选 |
| `resource.serviceInstanceId` | `service.instance.id` | 双向 | 可选；注意高基数 |
| `resource.environment` | `deployment.environment.name` | 双向 | Project 内环境名称 |
| `resource.attributes.*` | Resource Attributes | 双向受限 | 只接受合法 AttributeValue，敏感凭据名拒绝 |
| `source.name` | instrumentation scope name / telemetry SDK name | 规范化 | 精确来源由适配器记录 |
| `source.version` | instrumentation scope version | 规范化 | SDK/适配器版本 |

## 3. Trace/Span 核心映射

| SpringAgentOps | OpenTelemetry | 规则 |
|---|---|---|
| `traceId` | SpanContext TraceId | 32 位小写 hex、非全零 |
| `span.spanId` | SpanContext SpanId | 16 位小写 hex、非全零 |
| `span.parentSpanId` | Parent SpanId | 缺失父 Span不拒绝 |
| `span.traceFlags` | SpanContext TraceFlags | 两位小写 hex |
| `span.traceState` | SpanContext TraceState | 最多 512 字符；不解析为业务字段 |
| `span.name` | Span name | 稳定、低基数操作名 |
| `span.kind` | SpanKind | INTERNAL/CLIENT/SERVER/PRODUCER/CONSUMER |
| `span.startedAt` | Span start timestamp | RFC 3339，最高纳秒精度 |
| `span.endedAt` | Span end timestamp | v1.0.0 只接受已结束 Span |
| `span.status.code` | Span StatusCode | UNSET/OK/ERROR |
| `span.attributes` | Span Attributes | 类型和大小受限 |
| `span.events` | Span Events | 最多 128 |
| `span.links` | Span Links | 最多 32 |
| `span.error.type` | `error.type` / exception type | Error 时必填 |

OpenTelemetry Span 本身不包含 SpringAgentOps 的 `type`。类型按下表从语义属性/仪表化上下文规范化，不依赖 Span name 猜测。

## 4. Span Type 与 GenAI 操作

| SpringAgentOps Type | 推荐 `gen_ai.operation.name` | 推荐 SpanKind | 额外要求 |
|---|---|---|---|
| AGENT | `invoke_agent` / `invoke_workflow` | INTERNAL 或 CLIENT | 推荐 agent name/version |
| MODEL | `chat` / `generate_content` / `text_completion` / `embeddings` | CLIENT；进程内模型可 INTERNAL | 必填 request model |
| TOOL | `execute_tool` | INTERNAL；远程协议可 CLIENT | 必填 tool name |
| RETRIEVAL | `retrieval` | CLIENT 或 INTERNAL | operation 必须为 retrieval |
| EVALUATOR | 由评测 Feature 定义 | INTERNAL | 扩展属性使用 `springagentops.evaluator.*` |
| CUSTOM | 自定义 | 任意合法 SpanKind | 不得伪装为标准语义 |

## 5. GenAI Attribute 映射

| Attribute | 要求 | 内容/安全 |
|---|---|---|
| `gen_ai.operation.name` | MODEL/TOOL/RETRIEVAL 条件必填 | 低基数；使用官方 well-known value |
| `gen_ai.provider.name` | 可用时推荐 | 低基数提供方标识 |
| `gen_ai.request.model` | MODEL 必填 | 请求模型标识 |
| `gen_ai.response.model` | 可用时推荐 | 实际响应模型标识 |
| `gen_ai.agent.id` | 可用时推荐 | 可能高基数，不作为 Span name |
| `gen_ai.agent.name` | 可用时推荐 | Agent 显示/检索字段 |
| `gen_ai.agent.version` | 可用时推荐 | Agent 版本比较 |
| `gen_ai.tool.name` | TOOL 必填 | Tool 查询字段 |
| `gen_ai.tool.call.id` | 可用时推荐 | 高基数，仅详情/关联 |
| `gen_ai.usage.input_tokens` | 可用时推荐 | 非负整数 |
| `gen_ai.usage.output_tokens` | 可用时推荐 | 非负整数 |
| `gen_ai.usage.reasoning.output_tokens` | 可用时推荐 | 非负整数，实验性演进需映射测试 |

内容型 OTel 属性（例如输入/输出 messages、tool arguments/result、system instructions）不得直接放入 `attributes`。适配器必须映射到 `input`/`output` Content，并遵循默认 NOT_CAPTURED 与服务端再脱敏规则。

## 6. SpringAgentOps 扩展

扩展属性必须以 `springagentops.` 开头。保留建议：

```text
springagentops.agent.version
springagentops.prompt.version
springagentops.evaluator.name
springagentops.evaluator.version
springagentops.capture.policy_version
```

扩展不得复制或改义已有 OTel 字段。需要进入所有客户端的扩展必须先写入新契约版本和映射表。

## 7. 内容与异常

- OTel opt-in 输入/输出内容 → SpringAgentOps Content。
- 未启用内容采集 → `{state: NOT_CAPTURED}`。
- 已启用 → `{state: CAPTURED, mediaType, value}`，随后由服务端再脱敏。
- exception message 可能敏感，映射到 `error.message` 后仍进入脱敏路径。
- exception stacktrace 映射到 `error.stackTrace` Content，默认 NOT_CAPTURED。

## 8. 不映射或延后

- 原生 OTLP ResourceSpans/ScopeSpans envelope；
- OpenTelemetry Metrics 与 Logs；
- Streaming chunk 事件；
- 完整 tool definitions、system instructions 和 message history；
- Provider-specific 任意对象；
- Baggage；
- 采样策略配置。

这些能力需要独立 Feature 和安全评审，不能通过未知 Attribute 绕过内容策略。
