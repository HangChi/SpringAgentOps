# Trace Event Contract 数据模型

- Feature ID：`001-trace-event-contract`
- 状态：Accepted
- 模型层级：线协议与规范化领域输入，不是数据库表设计

## 1. 对象关系

```text
TraceBatch
├── Source
├── Resource
└── TraceEnvelope [1..100]
    ├── Status
    ├── EstimatedCost?
    └── Span [1..1000]
        ├── Status
        ├── Attributes
        ├── Event [0..128]
        ├── Link [0..32]
        ├── Content input?
        ├── Content output?
        └── Error?
```

## 2. TraceBatch

| 字段 | 必填 | 规则 | 说明 |
|---|---|---|---|
| `schemaVersion` | 是 | v1 为 `1.0.0` | SpringAgentOps 事件契约版本 |
| `sentAt` | 是 | RFC 3339，含时区 | 客户端发送时间，不参与 Span 耗时计算 |
| `source` | 是 | name/version | 产生 Batch 的 SDK/适配器 |
| `resource` | 是 | 见 Resource | Batch 内共享的服务来源 |
| `traces` | 是 | 1–100 | Trace envelope 列表 |

Batch 自身不包含 `projectId`。Project 只能由 API Key 的认证上下文确定。

## 3. Source

| 字段 | 必填 | 说明 |
|---|---|---|
| `name` | 是 | SDK 或适配器稳定名称，如 `springagentops-spring-boot-starter` |
| `version` | 是 | SDK/适配器版本 |
| `language` | 否 | `java`、`kotlin` 等低基数值 |
| `semanticConventionVersion` | 否 | 来源所遵循的 OTel/GenAI semantic convention 版本 |

Source 用于兼容诊断，不影响认证或业务幂等键。

## 4. Resource

| 字段 | 必填 | OTel 映射 |
|---|---|---|
| `serviceName` | 是 | `service.name` |
| `serviceNamespace` | 否 | `service.namespace` |
| `serviceInstanceId` | 否 | `service.instance.id` |
| `environment` | 是 | `deployment.environment.name` |
| `attributes` | 是 | 其他受限 Resource Attributes |

Resource Attributes 不得重复上述专用字段，也不得包含 API Key、Authorization 或 Cookie。

## 5. TraceEnvelope

| 字段 | 必填 | 规则 |
|---|---|---|
| `traceId` | 是 | 32 位小写十六进制、非全零 |
| `rootSpanId` | 条件 | `completion=COMPLETE` 时必填，且必须出现在当前 `spans` |
| `startedAt` | 是 | 不晚于 `endedAt` |
| `endedAt` | 是 | RFC 3339，含时区 |
| `status` | 是 | UNSET、OK、ERROR |
| `completion` | 是 | IN_PROGRESS、COMPLETE |
| `attributes` | 是 | Trace 级低基数扩展；不替代核心字段 |
| `estimatedCost` | 否 | CalculatedCost 或 UnavailableCost |
| `spans` | 是 | 1–1000，Span ID 在 envelope 内唯一 |

同一 Aggregate Trace 的多个 envelope 可以有不同 Resource 和时间摘要。服务端从已接受 Span 重新计算聚合值，不能盲信客户端摘要。

## 6. Span

| 字段 | 必填 | 规则 |
|---|---|---|
| `spanId` | 是 | 16 位小写十六进制、非全零 |
| `parentSpanId` | 否 | 与 Span ID 同格式；可暂时找不到父 Span |
| `type` | 是 | AGENT、MODEL、TOOL、RETRIEVAL、EVALUATOR、CUSTOM |
| `kind` | 是 | INTERNAL、CLIENT、SERVER、PRODUCER、CONSUMER |
| `name` | 是 | 1–255 字符，避免高基数实例 ID |
| `startedAt` | 是 | RFC 3339 |
| `endedAt` | 是 | 不早于 startedAt |
| `status` | 是 | Status |
| `attributes` | 是 | OTel/GenAI/扩展 Attribute |
| `events` | 是 | 0–128 |
| `links` | 是 | 0–32 |
| `input` | 否 | Content |
| `output` | 否 | Content |
| `error` | 条件 | status.code=ERROR 时必填 |

### 条件属性

| Span Type | 必填 Attribute |
|---|---|
| MODEL | `gen_ai.operation.name`、`gen_ai.request.model` |
| TOOL | `gen_ai.operation.name=execute_tool`、`gen_ai.tool.name` |
| RETRIEVAL | `gen_ai.operation.name=retrieval` |
| AGENT | 无额外硬性字段；推荐 `gen_ai.operation.name`、`gen_ai.agent.name` |
| EVALUATOR | 无额外硬性字段；扩展使用 `springagentops.evaluator.*` |
| CUSTOM | 无额外硬性字段 |

## 7. Status 与 Error

Status：

```text
UNSET  未显式判断成功或失败
OK     操作成功
ERROR  操作失败
```

`status.code=ERROR` 时必须提供 Error：

| 字段 | 必填 | 说明 |
|---|---|---|
| `type` | 是 | 稳定、低基数错误类型，如异常类名或协议错误码 |
| `message` | 否 | 最多 4096 字符，敏感且必须脱敏 |
| `stackTrace` | 否 | Content；默认 NOT_CAPTURED |

`status.message` 不单独存在，避免与 Error message 重复。

## 8. AttributeValue

允许类型：

- string（最多 4096 字符）；
- boolean；
- 64-bit 语义的 integer；
- finite number；
- 最多 64 项的同构 scalar array。

禁止对象、嵌套数组、null、NaN 和 Infinity。每个 Attributes 对象最多 128 项，key 为 1–256 字符。

核心字段优先于 Attribute。即使 Attributes 包含类似 `trace_id` 或 `span_id`，也不能改变核心关联。

## 9. Event

| 字段 | 必填 | 说明 |
|---|---|---|
| `name` | 是 | 稳定事件名称 |
| `timestamp` | 是 | RFC 3339 |
| `attributes` | 是 | 受限 Attribute |

异常事件可以存在，但不能替代 `status=ERROR` 和 Error 对象。

## 10. Link

| 字段 | 必填 | 说明 |
|---|---|---|
| `traceId` | 是 | 被关联 Trace ID |
| `spanId` | 是 | 被关联 Span ID |
| `traceFlags` | 否 | 两位小写十六进制 |
| `attributes` | 是 | Link Attributes |

Link 表示因果关系，不替代 parent/child 关系。

## 11. Content

### NOT_CAPTURED

```json
{
  "state": "NOT_CAPTURED"
}
```

禁止 `value`。`mediaType` 可省略。

### CAPTURED

```json
{
  "state": "CAPTURED",
  "mediaType": "application/json",
  "value": {"city": "Shanghai"}
}
```

`value` 可以是 JSON string、number、boolean、object、array 或 null，但序列化后最多 64 KiB。CAPTURED 只表示客户端发送了内容，不表示已安全脱敏。

## 12. EstimatedCost

### CALCULATED

```json
{
  "status": "CALCULATED",
  "amount": 0.00125,
  "currency": "USD",
  "priceVersion": "openai-2026-07-01"
}
```

`amount` 必须非负。`priceVersion` 标识计算所用价目表/配置版本，而非模型版本。

### UNAVAILABLE

```json
{
  "status": "UNAVAILABLE",
  "reason": "PRICE_NOT_CONFIGURED"
}
```

reason 建议值：`PRICE_NOT_CONFIGURED`、`MODEL_UNKNOWN`、`USAGE_UNAVAILABLE`、`CURRENCY_UNAVAILABLE`。

## 13. 服务端规范化模型

线协议通过后，后续 Ingestion Feature 应转换为：

```text
ValidatedTraceBatch
├── authenticatedProjectId
├── idempotencyKey
├── requestDigest
├── normalizedResource
└── ValidatedTraceEnvelope[]
    └── ValidatedSpan[]
        ├── normalized timestamps/attributes
        ├── rawDigest (internal only)
        └── redacted content/error/attributes
```

只有完成脱敏的值才能进入 Trace 模块命令。数据库主键、分区键、列类型和 Content 对象引用由后续 Feature 定义。

## 14. 业务不变量

1. Project 来源只能是认证上下文。
2. Trace/Span ID 格式合法且 Span 在 Trace 内唯一。
3. 所有 Span 已结束，时间范围合法。
4. COMPLETE envelope 包含当前 rootSpanId。
5. ERROR Span 提供 Error，非 ERROR Span不得携带 Error。
6. NOT_CAPTURED 不含 value，CAPTURED 必须含 value。
7. CALCULATED Cost 字段完整，UNAVAILABLE 不含 amount。
8. 相同 Span 业务键不可被不同内容覆盖。
9. 未知核心字段拒绝，合法未知 Attributes 保留。
10. 原始敏感内容不得越过脱敏边界。
