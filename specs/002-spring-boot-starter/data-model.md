# Spring Boot Starter Runtime Model

- Feature ID：`002-spring-boot-starter`
- 状态：Accepted
- 模型层级：宿主进程内瞬时模型，不是数据库设计

## 1. 对象关系

```text
StarterRuntime
├── StarterConfiguration
├── ObservationAdapter
├── ContentRedactor
├── BoundedTelemetryQueue<CompletedSpanRecord>
├── BatchAssembler
├── TraceTransport
└── StarterDiagnostics

CompletedSpanRecord
├── TraceContext
├── ResourceIdentity
├── SpanMetadata
└── CaptureContent? input/output/error-stack

ExportBatch
├── IdempotencyKey
├── UncompressedPayloadBytes
├── OptionalGzipBytes
└── AttemptState
```

## 2. `CompletedSpanRecord`

| 字段 | 类型 | 不变量 |
|---|---|---|
| traceId | 32-char lowercase hex | 非全零；来自活动上下文或安全生成 |
| spanId | 16-char lowercase hex | 非全零 |
| parentSpanId | optional 16-char hex | 不等于 spanId |
| type | MODEL / TOOL / AGENT | 本 Feature 只生产已批准映射 |
| startedAt / endedAt | Instant | endedAt ≥ startedAt |
| status | UNSET / OK / ERROR | ERROR 时 error type 必须存在 |
| attributes | immutable bounded map | 只包含 001 允许的标量/数组与白名单映射 |
| contents | CaptureContent set | 入队前已经脱敏或 NOT_CAPTURED |
| completionHint | IN_PROGRESS / COMPLETE | 只有观察到根结束时声明 COMPLETE |

对象创建后不可修改。任何 Spring AI 类型必须在 adapter 边界被消除。

## 3. `CaptureContent`

```text
NotCaptured(reason)
Captured(mediaType?, redactedValue)
```

`reason` 只用于本地低基数诊断，不进入 001 Content。允许值：`DISABLED`、`SOURCE_UNAVAILABLE`、`REDACTION_FAILED`、`LIMIT_EXCEEDED`、`UNSUPPORTED_TYPE`。

CAPTURED 的 value 必须是脱敏后的独立副本，不得引用可能被业务代码继续修改的对象。

## 4. `BoundedTelemetryQueue`

状态：`OPEN → DRAINING → CLOSED`。

- `offer(record)` 只返回 `ENQUEUED`、`DROPPED_OLDEST`、`DROPPED_NEWEST` 或 `CLOSED`；
- 操作不得等待网络或无界等待锁；
- size 始终在 `[0, capacity]`；
- capacity 启动后不可变；
- close 幂等，CLOSED 后拒绝新记录。

## 5. `ExportBatch`

| 字段 | 不变量 |
|---|---|
| idempotencyKey | 16–128 chars；batch 生命周期内不变 |
| payload | 满足 001 v1.0.0 的确定字节；重试不变 |
| traceCount/spanCount | 不超过配置软限制与 001 硬限制 |
| contentBytes | 单项和 batch 总量不超过 001 |
| createdAt | 首次组批时间 |
| attempt | 从 1 开始且不超过最大次数 |

GZIP bytes 可以惰性计算一次并缓存，但 digest/幂等绑定的是未压缩 payload。

## 6. `ExportOutcome`

```text
ACCEPTED       HTTP 202
PARTIAL        HTTP 207, terminal
RETRYABLE      I/O, 429, 503
TERMINAL       400, 401, 409, 413, 415, 500, exhausted
```

Outcome 只携带安全 code、计数与可选 retryAfter，不保留响应中的不受信任 message 或 body。

## 7. `StarterDiagnostics`

允许的指标维度：

- `springagentops.queue.size` gauge；
- `springagentops.queue.dropped{policy,reason}`；
- `springagentops.spans.captured{type,status}`；
- `springagentops.export.batches{outcome}`；
- `springagentops.export.retries{reason}`；
- `springagentops.mapping.failures{reason}`；
- `springagentops.content.failures{reason}`。

禁止标签：Project API Key、Project ID、Trace/Span ID、service name、endpoint、模型输入/输出、tool args/result、异常 message。

## 8. 生命周期不变量

- 业务线程从不拥有 `ExportBatch` 的发送生命周期；
- 同一个 `CompletedSpanRecord` 最多属于一个待发送 batch；
- RETRYABLE batch 在终态前不得与新数据合并或改变 payload；
- 停止后不得重启同一 runtime 实例；ApplicationContext 重启创建新实例；
- 内存队列不提供进程崩溃恢复保证。
