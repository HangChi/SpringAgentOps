# Trace Event Contract 技术计划

- Feature ID：`001-trace-event-contract`
- 状态：Accepted
- 前置：`spec.md` 与 `clarification.md` 已获批
- 实现范围：契约与验证资产，不包含生产业务代码

## 1. 技术背景

该 Feature 为后续 Starter、Ingestion、Trace Store 和 Console 建立共同事实源。契约使用 OpenAPI 3.1.1 与 JSON Schema Draft 2020-12，核心字段对齐 OpenTelemetry Trace 概念，GenAI 字段通过映射文档隔离其 Development 状态。

## 2. 交付物

```text
specs/001-trace-event-contract/
├── spec.md
├── clarification.md
├── plan.md
├── data-model.md
├── quickstart.md
├── tasks.md
├── traceability.md
├── contracts/
│   ├── README.md
│   ├── ingestion.openapi.yaml
│   ├── trace.schema.json
│   ├── opentelemetry-mapping.md
│   └── examples/
│       ├── valid-trace-batch.json
│       ├── accepted-response.json
│       ├── partial-response.json
│       └── idempotency-conflict.json
└── checklists/
    ├── specification.md
    ├── architecture.md
    ├── contract.md
    └── implementation-readiness.md
```

## 3. 契约结构

### 3.1 单一事实源

`trace.schema.json` 是请求数据模型的规范 Schema。OpenAPI 请求体通过外部 `$ref` 引用其 `$defs/TraceBatch`，避免复制两份字段定义。

HTTP Header、状态码、鉴权、限流和响应模型由 `ingestion.openapi.yaml` 定义。OpenTelemetry 语义映射由 `opentelemetry-mapping.md` 定义。

### 3.2 校验分层

```text
HTTP 安全检查
  → Content-Type / Content-Encoding / 压缩体积
  → 流式解压与解压体积
  → JSON 语法
  → Batch envelope（schemaVersion/resource/traces array）
  → 每个 Trace/Span 的 JSON Schema 与语义校验
  → 请求级幂等
  → Span 级幂等
  → 脱敏
  → 后续 Feature 的持久化
```

为了实现部分成功，生产实现不得直接使用“整个请求 Schema 失败即 HTTP 400”的默认框架行为。Envelope 不可解析时整体拒绝；item 级错误进入 207 响应。

## 4. 后续模块责任

本 Feature 不实现模块，但规定后续边界：

| 模块 | 责任 |
|---|---|
| `ingestion` | HTTP 安全检查、Envelope/item 校验、API Key/Project 解析、幂等、脱敏编排、响应组装 |
| `policy` | Project 采集开关与脱敏规则，不接受 Ingestion 绕过 |
| `trace` | 接受规范化且已脱敏的 Trace/Span，聚合跨 Resource Trace |
| `project` | API Key 到 Project/Environment 的认证与授权 |
| `audit` | 记录策略变更；不记录 Content 原文 |
| `shared` | 可放置纯技术性 Contract Validator；不得承载 Trace 领域规则 |

模块接口只传递经过验证的命令对象。未经脱敏的 CAPTURED Content 不得发布为领域事件或写入 Outbox。

## 5. 规范化数据流

1. 读取认证 Header，解析 Project，不从请求体接受 Project ID。
2. 在读取/解压过程中应用 2 MiB/10 MiB 上限。
3. 解析 Batch envelope 并检查 `schemaVersion=1.0.0`。
4. 逐 Trace/Span 校验格式、跨字段规则和 Batch 总量。
5. 在 Project 范围内检查 Idempotency-Key；冲突则整体返回 409。
6. 对 item 计算规范摘要并检查 `(projectId, traceId, spanId)`。
7. 对 CAPTURED Content、错误 message 和敏感 Attributes 应用 Project 脱敏。
8. 将规范化且已脱敏的命令交给 Trace 模块（后续 Feature）。
9. 聚合每个 Trace 的 ACCEPTED/DUPLICATE/REJECTED 结果并返回 202 或 207。

## 6. Trace 聚合规则

- Aggregate key：`projectId + traceId`。
- Resource 是 Span 的来源上下文，不是 Trace 唯一键的一部分。
- Aggregate `startedAt` 取已接受 Span/Envelope 的最小开始时间。
- Aggregate `endedAt` 取已接受 Span/Envelope 的最大结束时间。
- Aggregate status：存在 ERROR Span 时为 ERROR；否则有 OK 时为 OK；否则 UNSET。
- 只有根生产者提交 `completion=COMPLETE` 且 `rootSpanId` 有效时，聚合 Trace 可进入 COMPLETE。
- 迟到 Span 可被接受并重新计算时间、Token、费用和状态，但不能修改已存在 Span。
- 缺少父 Span 是 unresolved relation，不是 ingestion error。

聚合与超时状态的持久化实现属于后续 Trace Feature，但必须遵循上述契约语义。

## 7. 幂等设计

### 请求级

持久化记录至少包含 Project、Idempotency-Key、未压缩 payload digest、HTTP status、response digest/body、首次处理时间和过期时间。

处理顺序要求先完成安全解析和 envelope 校验，再绑定 Key；对于已绑定 Key，Body digest 不同立即返回 409。并发首写必须通过唯一约束或等效原子操作收敛为一个结果。

### Span 级

规范 Span digest 必须：

- 包含核心字段、Resource、Attributes、Events、Links、Content 状态和值；
- 在脱敏前计算，用于识别客户端是否重用了 Span ID；
- 不进入普通日志或公开响应；
- 使用稳定规范化算法，算法版本必须可迁移。

出于安全原因，原始 payload digest 和 Span digest 只用于等价判断，不作为身份凭据。

## 8. 错误策略

### 整体 HTTP 错误

| HTTP | Code | 场景 |
|---:|---|---|
| 400 | `INVALID_JSON` | 无法解析 JSON |
| 400 | `INVALID_BATCH_ENVELOPE` | 缺少 schemaVersion/resource/traces |
| 400 | `UNSUPPORTED_SCHEMA_VERSION` | 不支持声明版本 |
| 401 | `INVALID_API_KEY` | 缺失、无效或吊销 Key |
| 409 | `IDEMPOTENCY_KEY_REUSED` | 相同 Key、不同 Body |
| 413 | `COMPRESSED_PAYLOAD_TOO_LARGE` | 压缩体超过 2 MiB |
| 413 | `DECOMPRESSED_PAYLOAD_TOO_LARGE` | 解压后超过 10 MiB |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | 非 application/json 或未知编码 |
| 429 | `RATE_LIMITED` | Project 配额/限流 |
| 500 | `INTERNAL_ERROR` | 未预期错误，不能暴露内部信息 |
| 503 | `INGESTION_UNAVAILABLE` | 暂时无法接受，允许安全重试 |

### Item 错误

典型 code 包括 `INVALID_TRACE_ID`、`INVALID_SPAN_ID`、`DUPLICATE_SPAN_ID_IN_TRACE`、`INVALID_TIME_RANGE`、`MISSING_REQUIRED_ATTRIBUTE`、`CONTENT_LIMIT_EXCEEDED`、`SPAN_CONFLICT` 和 `BATCH_SPAN_LIMIT_EXCEEDED`。

错误 `path` 使用 RFC 6901 JSON Pointer 指向请求项。错误响应只返回摘要，不回显非法值。

## 9. 安全计划

- API Key 只存在于认证 Header，不出现在 Schema、示例值、日志和错误中。
- CAPTURED Content、`error.message` 和所有 Attributes 进入敏感处理路径。
- JSON 解析器必须限制嵌套深度、字符串长度、数字范围和数组长度。
- GZIP 采用流式计数，不能先完整解压到内存后再检查。
- JSON Schema 中的 `unevaluatedProperties: false` 防止核心字段走私。
- UI 或日志展示 Contract 错误时必须转义不可信 name/path/message。
- 生产代码测试使用 secret canary，证明原文不进入 Repository、Outbox、Log appender 或 Telemetry exporter。

## 10. 兼容与版本

### v1.x 兼容变更

- 新增可选字段；
- 新增可选 Attribute；
- 放宽上限或接受更多标准 Attribute；
- 新增非破坏性响应错误 code（客户端必须按未知 code 安全降级）。

### 需要 v2 的变更

- 新增必填字段；
- 删除、重命名或改义字段；
- 收紧既有合法值/上限；
- 改变 ID、时间、幂等、部分成功或 Content 状态语义；
- 将未知字段从拒绝改为影响核心处理。

服务端可以同时支持多个主版本。客户端不得在服务端返回 unsupported 时自动降级并重发敏感数据。

## 11. 测试计划

### Schema

- metaschema 校验；
- 有效示例通过；
- 每个 required、pattern、enum、limit 和 conditional 具有负向 fixture；
- MODEL/TOOL/RETRIEVAL 条件属性测试；
- Content state/value 条件测试；
- Cost calculated/unavailable 分支测试。

### OpenAPI

- YAML 解析与 OpenAPI lint；
- 外部 `$ref` 可解析；
- 每个 response example 满足对应 Schema；
- security scheme、Header 和状态码存在性测试。

### 后续实现契约测试

- 202、207、400、401、409、413、415、429、503；
- 相同 Key 同 Body、相同 Key 不同 Body、并发重复；
- 跨服务/乱序/迟到 Span；
- 部分成功不回滚有效项；
- 压缩炸弹、超限 Attributes/Content；
- 原文不落盘、不入日志、不入 Outbox；
- Project 之间 Key 和 Trace ID 不互相冲突。

## 12. 迁移与回滚

本 Feature 尚无生产数据迁移。契约发布后：

- Schema 和 OpenAPI 必须作为不可变版本随发布物分发；
- 修正文案不改变 `schemaVersion`；
- 改变验证结果必须按兼容规则提升版本；
- 服务端部署回滚时，必须确保仍支持已经公开接受的 Schema 主版本；
- 若发现安全问题，可临时关闭 Content CAPTURED 接收，但必须返回明确错误并发布兼容/安全说明，不能静默丢弃。

## 13. 风险

| 风险 | 缓解 |
|---|---|
| GenAI 语义约定变化 | 显式映射和 semanticConventionVersion；核心字段不依赖实验性属性 |
| Schema 与 OpenAPI 漂移 | OpenAPI 外部引用 JSON Schema；CI 解析引用 |
| 部分成功被框架整体校验破坏 | 分层 validator；专门契约测试 |
| 幂等摘要算法变化 | 算法版本化；首次值不可覆盖 |
| Content 泄露 | 默认 NOT_CAPTURED；持久化前服务端脱敏；secret canary 测试 |
| 限制过低影响真实 Agent | 上限集中定义并监控拒绝率；提升上限属于兼容变更 |

## 14. Gate 退出条件

- `spec.md` 无阻塞澄清项且需求可验证；
- ADR-0002/0003 已接受或存在已接受替代决策；
- JSON Schema、OpenAPI 和示例自动校验通过；
- 追踪矩阵覆盖所有 Feature 需求；
- Specification、Architecture、Contract 三份 checklist 经维护者签字；
- 后续实现任务不在本 Feature 内提前执行。
