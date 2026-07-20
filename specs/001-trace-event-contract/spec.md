# Feature Specification：Trace Event Contract

- Feature ID：`001-trace-event-contract`
- 状态：Accepted（Contract Ready）
- 目标版本：v0.0.1
- 负责人：项目维护者
- 创建日期：2026-07-20
- 批准日期：2026-07-21
- 依赖：项目宪法、平台 PRD、ADR-0002、ADR-0003

## 1. 目的

在开发 Spring Boot Starter、Java SDK、Ingestion Controller、Trace Store 和 Trace Console 之前，定义唯一、可版本化、可验证的 Trace 批量上报契约。

该契约必须让不同客户端对 Trace/Span、资源、状态、内容、幂等、部分成功和错误语义具有一致理解，并保留与 OpenTelemetry 的明确映射。

## 2. 用户故事

作为 Spring AI 开发者，我希望 Starter 产生的模型、工具和检索事件可以通过稳定契约上报，使服务端能够安全、幂等地接收并重建一次 Agent 执行。

作为 SDK 与平台维护者，我希望契约独立于具体 Java 类型和数据库结构，使客户端、服务端、前端和测试能够使用同一个事实源演进。

作为安全负责人，我希望契约明确区分“未采集内容”和“已采集内容”，并强制所有已采集内容在持久化前经过服务端脱敏。

## 3. 范围

本 Feature 包含：

- `POST /api/v1/ingestion/traces:batch` 的 OpenAPI 契约；
- Trace Batch、Resource、Trace、Span、Event、Link、Content 和 Cost 的 JSON Schema；
- Trace ID、Span ID、时间、状态和 Span Type 规则；
- OpenTelemetry Trace 与 GenAI 属性映射；
- Schema Version 与兼容策略；
- 请求级与 Span 级幂等语义；
- 跨服务、乱序和迟到 Span 的接收语义；
- GZIP、批次/字段大小限制和部分成功响应；
- 内容采集状态、脱敏边界和安全错误响应；
- 可校验的有效、部分失败和无效示例。

## 4. 非目标

本 Feature 不包含：

- Spring Boot Starter 或 Java SDK 实现；
- Ingestion Controller、Repository、数据库迁移或 ContentStore 实现；
- 原生 OTLP 接收端点；
- Trace 查询 API 或 Console 页面；
- 采样、计费价格目录或自动价格抓取；
- Project/API Key 的创建与管理流程；
- Evaluation、GitHub 或 Prompt 功能；
- 对 OpenTelemetry 所有信号和全部实验性字段的无条件透传。

## 5. 术语

- **Batch**：一次 HTTP 请求中的 Trace 集合，共享一个 Resource。
- **Resource**：产生遥测的服务和环境信息。
- **Trace envelope**：某个 Resource 对一个逻辑 Trace 的上报片段。
- **Aggregate Trace**：服务端按 Project + Trace ID 合并多个 Resource 片段后的逻辑 Trace。
- **Content**：输入、输出、工具参数、工具结果或堆栈等可能敏感的大字段。
- **Semantic rejection**：HTTP/JSON 外壳有效，但某个 Trace 或 Span 违反业务契约。

## 6. 功能需求

### FR-TEC-001：批量契约

系统必须提供版本化的 Trace 批量上报契约，路径为 `POST /api/v1/ingestion/traces:batch`，请求体必须包含 `schemaVersion`、`resource` 和非空 `traces`。

### FR-TEC-002：Schema Version

每个 Batch 必须声明 `schemaVersion`。v0.0.1 只接受 `1.0.0`；服务端遇到不支持版本时必须返回 `UNSUPPORTED_SCHEMA_VERSION`，不得按最接近版本猜测解析。

### FR-TEC-003：标准标识

Trace ID 必须是 32 位小写十六进制且不全为零，Span ID 必须是 16 位小写十六进制且不全为零。Trace 内的 Span ID 必须唯一。

### FR-TEC-004：Resource

Batch 必须声明非空 `serviceName` 与 `environment`，并可声明 `serviceNamespace`、`serviceInstanceId` 和受限 Resource Attributes。服务端必须将 Resource 与该 Batch 中的每个 Trace/Span 关联。

### FR-TEC-005：Trace 摘要

每个 Trace envelope 必须包含 `traceId`、`startedAt`、`endedAt`、`status`、`completion` 和非空 `spans`。`endedAt` 不得早于 `startedAt`。

### FR-TEC-006：Span 模型

每个 Span 必须包含 `spanId`、`type`、`kind`、`name`、`startedAt`、`endedAt`、`status` 和 `attributes`。Span Type 至少支持 `AGENT`、`MODEL`、`TOOL`、`RETRIEVAL`、`EVALUATOR`、`CUSTOM`。

### FR-TEC-007：跨服务与乱序

相同 Project 下，不同 Resource 可以使用相同 Trace ID 上报 Span。缺少父 Span 的子 Span必须被接受为暂时未解析关系；后续父 Span 到达后可以完成关联。

### FR-TEC-008：OpenTelemetry 映射

契约必须定义 Trace/Span 核心字段和 OpenTelemetry Trace、Resource、SpanKind、Status 与 GenAI 属性的双向映射。SpringAgentOps 扩展属性必须使用 `springagentops.` 命名空间。

### FR-TEC-009：内容状态

Span 输入和输出必须通过 Content 对象表示。Content 必须明确声明 `NOT_CAPTURED` 或 `CAPTURED`，不得用缺失字段或空字符串代替“未采集”。仅 `CAPTURED` 可以携带 `value`。

### FR-TEC-010：持久化前脱敏

任何 `CAPTURED` 内容均必须被视为不可信敏感数据。服务端必须在数据库、ContentStore、Outbox、日志或平台自身遥测写入之前执行脱敏，不得信任客户端声称已脱敏。

### FR-TEC-011：Span 级幂等

Span 的业务幂等键必须为 `(projectId, traceId, spanId)`。完全相同的重复 Span 返回 `DUPLICATE`；相同键但规范化内容不同的 Span 返回 `SPAN_CONFLICT`，不得覆盖首次接受的 Span。

### FR-TEC-012：请求级幂等

每个请求必须携带 `Idempotency-Key`。相同 Project、相同 Key、相同未压缩请求体必须重放原始响应；相同 Key 对应不同请求体必须返回 HTTP 409 和 `IDEMPOTENCY_KEY_REUSED`。

### FR-TEC-013：部分成功

服务端必须按 Trace 和 Span 返回接受、重复或拒绝结果。有效外壳中存在语义拒绝时返回 HTTP 207；全部 Trace 均被接受或判定重复时返回 HTTP 202。单个无效 Trace 不得导致其他有效 Trace 回滚。

### FR-TEC-014：压缩与限制

接口必须支持 `Content-Encoding: gzip`，并同时限制压缩体积、解压体积、Trace 数、总 Span 数、单 Trace Span 数、Attributes、Events、Links 和 Content 大小。超限必须返回稳定错误代码。

### FR-TEC-015：错误契约

批次响应和 HTTP 错误必须提供机器可读 `code`、人类可读 `message`、`requestId`，并在适用时提供 JSON Pointer `path`。响应不得回显 API Key、Content 原文或内部堆栈。

### FR-TEC-016：扩展与未知字段

核心契约对象必须拒绝未知顶层字段；厂商或实验性数据只能放入受限 `attributes`。未知 Attribute 必须在满足名称、类型、数量和大小限制时保留，不得改变核心字段语义。

### FR-TEC-017：费用表达

估算费用必须区分 `CALCULATED` 与 `UNAVAILABLE`。已计算费用必须同时声明非负金额、ISO 4217 三字母币种和 `priceVersion`；未知费用不得以零值冒充。

### FR-TEC-018：可验证示例

契约必须提供至少一个有效 Batch、一个部分成功响应和一个幂等冲突错误示例，并在自动化校验中验证示例与 Schema 一致。

## 7. 非功能与安全需求

### NFR-TEC-COMPAT-001

契约采用语义化版本。新增可选字段可提升次版本；收紧校验、删除字段、改名、改变含义或新增必填字段必须提升主版本。

### NFR-TEC-PERF-001

服务端必须在读取完整请求前实施压缩体积限制，并在流式解压过程中实施解压体积限制，以防止压缩炸弹。

### NFR-TEC-REL-001

请求幂等记录必须至少保留 24 小时。重试相同请求必须得到相同 HTTP 状态和等价响应体。

### NFR-TEC-SEC-001

接口必须通过 `X-SpringAgentOps-Api-Key` 认证调用方，并由认证结果确定 Project；请求体不得接受 `projectId` 来改变归属。

### NFR-TEC-SEC-002

Content、错误消息和 Attributes 均视为不可信输入，必须执行大小限制、结构限制、日志抑制和持久化前脱敏。

### NFR-TEC-TEST-001

JSON Schema、OpenAPI 和所有示例必须在 CI 中自动解析与校验；契约测试必须覆盖有效、边界、部分成功、重复、冲突、越权、GZIP 和超限场景。

## 8. 固定限制（v1.0.0）

| 项目 | 限制 |
|---|---:|
| 压缩请求体 | 2 MiB |
| 解压请求体 | 10 MiB |
| 每 Batch Trace 数 | 1–100 |
| 每 Batch Span 总数 | 1–5000 |
| 每 Trace Span 数 | 1–1000 |
| 每个 Attributes 对象条目数 | 128 |
| Attribute key | 1–256 字符 |
| Attribute string value | 4096 字符 |
| Attribute array | 64 项，仅同类标量 |
| 每 Span Event 数 | 128 |
| 每 Span Link 数 | 32 |
| 单个 Content 序列化值 | 64 KiB |
| 每 Batch Content 序列化总量 | 1 MiB |
| name / serviceName / environment | 1–255 字符 |
| error.message | 4096 字符 |

服务端部署可以配置更低的保护性限制，但必须通过文档或能力端点公开；不得静默接受超出契约上限的数据。

## 9. 验收场景

### AC-TEC-001：有效模型 Trace

```gherkin
Given 一个 schemaVersion 为 1.0.0 的有效 Batch
And MODEL Span 包含 gen_ai.operation.name 和 gen_ai.request.model
When 客户端使用有效 Project API Key 和新的 Idempotency-Key 上报
Then 服务端返回 202
And Trace 与 Span 结果均为 ACCEPTED
```

### AC-TEC-002：跨服务乱序 Span

```gherkin
Given 服务 B 先上报一个引用未知 parentSpanId 的 Span
When 服务 A 随后使用相同 Trace ID 上报父 Span
Then 两个请求均被接受
And 服务端最终可以构造父子关系
```

### AC-TEC-003：完全重复

```gherkin
Given 一个请求已经成功处理
When 客户端使用相同 Idempotency-Key 和相同请求体重试
Then 服务端返回与首次等价的响应
And 不创建重复 Span
```

### AC-TEC-004：幂等键冲突

```gherkin
Given 一个 Idempotency-Key 已绑定请求体 A
When 同一 Project 使用该 Key 上报请求体 B
Then 服务端返回 409 IDEMPOTENCY_KEY_REUSED
And 不处理请求体 B
```

### AC-TEC-005：部分成功

```gherkin
Given Batch 中一个 Trace 有效且另一个 Span ID 非法
When 服务端处理该 Batch
Then 返回 207
And 有效 Trace 被接受
And 无效 Trace 结果包含 JSON Pointer 和 INVALID_SPAN_ID
```

### AC-TEC-006：默认不采集内容

```gherkin
Given Span 输入的 state 为 NOT_CAPTURED
When 服务端处理并持久化 Span
Then 不存在 input value
And 查询层能够区分 NOT_CAPTURED 与空内容
```

### AC-TEC-007：采集内容先脱敏

```gherkin
Given CAPTURED Content 包含 password 和 authorization
When 服务端处理 Batch
Then 原文不得进入数据库、ContentStore、Outbox、日志或平台遥测
And 持久化值已应用 Project 脱敏策略
```

### AC-TEC-008：未知 Schema Version

```gherkin
Given Batch 声明 schemaVersion 2.0.0
When 当前服务端仅支持 1.0.0
Then 返回 400 UNSUPPORTED_SCHEMA_VERSION
And 不处理任何 Trace
```

## 10. 成功标准

- OpenAPI 与 JSON Schema 可被标准工具解析。
- 有效示例通过 Schema；故意无效 fixtures 按预期失败。
- 平台需求、Feature 需求、契约节点、任务和测试之间无断链。
- OQ-001、OQ-002、OQ-005、OQ-006、OQ-007、OQ-008 形成明确结论。
- 在 Contract Ready 获批前，不开始 Starter、Ingestion Controller 或 Trace Console 实现。
