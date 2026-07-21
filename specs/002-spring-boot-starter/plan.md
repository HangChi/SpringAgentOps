# Spring Boot Starter 技术计划

- Feature ID：`002-spring-boot-starter`
- 状态：Accepted
- 前置：`spec.md` 与 `clarification.md` 已获批
- 实现范围：Java SDK core、Spring AI adapter、Spring Boot Starter、测试与示例

## 1. 技术背景

该 Feature 是 001 契约的第一个生产者。Spring AI 已通过 Micrometer Observation 提供 ChatModel 与 Tool Calling 的 tracing 信息，但敏感内容默认不导出。Starter 必须把稳定、已结束的观察结果转换为 001 事件，并把网络、压缩和重试移出业务线程。

首个实现基线：Java 21、Spring Boot 3.5.x、Spring AI 1.1.x、Micrometer Observation/Tracing、Maven Wrapper。

## 2. 模块与职责

```text
sdk/
├── spring-agentops-sdk-core/
│   ├── 001 事件 DTO/serializer
│   ├── ContentRedactor
│   ├── bounded queue + batch assembler
│   ├── TraceTransport + HTTP implementation
│   └── retry/lifecycle/metrics
├── spring-agentops-spring-ai/
│   └── Spring AI Observation → normalized completed span
└── spring-agentops-spring-boot-starter/
    ├── auto-configuration
    ├── configuration properties + metadata
    └── dependency aggregation
```

`sdk-core` 不得引用 Spring AI 类型。`spring-ai` adapter 只依赖 core 的最小 ingest port。Starter 组合并条件化创建 Bean，不承载领域算法。

## 3. 数据流

```text
Completed Spring AI Observation
  → extract stable metadata
  → map IDs/type/status/time
  → capture content only when explicitly enabled
  → apply bounded client redaction
  → enforce single-item limits
  → non-blocking offer CompletedSpanRecord
  → worker groups by Resource + Trace
  → build immutable TraceBatch bytes + Idempotency-Key
  → optional GZIP
  → HTTP POST to 001 endpoint
  → classify response / retry unchanged batch / record metrics
```

业务线程只允许执行 Observation 读取、确定性映射、已编译脱敏和一次有界非阻塞 `offer`。不得等待 worker、Future、网络或锁竞争队列。

## 4. Runtime 模型

详细不变量见 `data-model.md`。主要对象：

- `CompletedSpanRecord`：不可变、已结束、已脱敏的内部输入；
- `CaptureContent`：NOT_CAPTURED 或客户端已脱敏 CAPTURED；
- `ExportBatch`：确定的未压缩 bytes、Idempotency-Key 与 attempt 状态；
- `ExportOutcome`：ACCEPTED、PARTIAL、RETRYABLE、TERMINAL；
- `StarterDiagnostics`：仅低基数计数与 gauge。

这些对象不是持久化实体。实现不得创建客户端数据库或磁盘 spool。

## 5. 自动配置

自动配置使用 `@AutoConfiguration`、`@ConditionalOnClass`、`@ConditionalOnProperty` 和 `@ConditionalOnMissingBean`，通过 `AutoConfiguration.imports` 注册，不使用组件扫描。

条件顺序：

1. classpath 存在 Spring AI Observation 与 Micrometer 类型；
2. `springagentops.enabled=true`；
3. 配置属性绑定并校验；
4. 创建默认 redactor、ID generator、queue、transport、worker 与 adapter；
5. 用户 Bean 覆盖公共扩展点时默认实现 back off。

关闭状态不得解析或记录 API Key，不创建 executor，并且 Actuator condition report 只能出现属性名与关闭原因。

## 6. Observation 映射

映射事实源为 `contracts/observation-mapping.md` 和 001 OTel mapping：

- ChatModel → MODEL；
- Tool Calling → TOOL；
- 可获得的外层 ChatClient context → AGENT/root context；
- 当前 Trace Context → traceId/spanId/parentSpanId；
- Observation start/stop/error → RFC 3339 纳秒时间、Status 与 Error；
- model/token/tool 元数据 → 明确白名单属性；
- prompt/completion/tool args/result → Content，永不作为普通 attribute 旁路。

若 Spring AI patch 版本缺少某个可选 accessor，adapter 省略对应可选字段并计数，不使用反射读取内部私有状态。

## 7. Queue 与并发

- 单 producer 操作必须有界且非阻塞；实现可用经过基准验证的 MPSC 队列或短临界区结构。
- 容量固定，启动后不动态扩容。
- DROP_NEWEST：拒绝当前记录；DROP_OLDEST：原子移除最旧记录后尝试一次加入当前记录。
- worker 是队列的唯一 drain owner；batch assembler 不与业务线程共享可变 Trace 容器。
- shutdown 从 RUNNING → DRAINING → STOPPED 单向转换，重复 close 幂等。
- 指标只使用固定枚举标签，禁止 Trace/Span/Project/service 名作为 counter 标签。

## 8. Batch 与 HTTP

- assembler 同时满足配置软阈值和 001 硬上限；下一个 item 会越界时先封口当前 batch。
- `ExportBatch` 在首次发送前一次性序列化，重试不得重建 JSON。
- Idempotency-Key 在 batch 创建时生成并与 bytes 绑定。
- Project API Key 只在 transport 最后一步写入 header，不进入 batch model。
- GZIP 在 worker 执行；压缩与解压后上限在发送前检查。
- 202 为全部成功；207 为终态部分结果；429/503/I/O 为可重试；其他规定响应为终态失败。
- 401 触发安全诊断计数但不输出 key；409 表示客户端幂等不变量被破坏，停止该批并发出高优先级诊断。

## 9. 内容与脱敏

默认不读取内容 accessor。开启后：

1. 按内容类型限制读取/序列化大小；
2. 执行固定字段、Header、Query、JSON Path、正则规则；
3. 使用不可逆常量替换，不保留匹配原文；
4. 超限、解析失败或 redactor 异常时返回 NOT_CAPTURED；
5. 只把结果交给 queue。

规则在启动时编译，非法规则导致安全、无秘密的配置失败。自定义 `ContentRedactor` 必须满足相同 fail-closed 契约。

## 10. 错误与故障隔离

| 故障 | 业务线程行为 | Worker/诊断行为 |
|---|---|---|
| Observation 字段缺失 | 忽略可选字段或丢弃遥测 | `mapping.failure` 计数 |
| redactor 失败 | 内容降级 NOT_CAPTURED | `content.redaction.failure` 计数 |
| queue full | 按策略丢弃，不阻塞 | `queue.dropped` 计数 |
| serialization/limit | 丢弃对应 item/batch | 记录安全类别，不含内容 |
| I/O、429、503 | 无影响 | 有界重试 |
| 207 | 无影响 | 记录 item 结果，不整批重试 |
| 400/401/409/413/415/500 | 无影响 | 终止该批并计数 |
| worker 未捕获异常 | 无影响 | supervisor 捕获、计数并继续或安全停止 |

所有 adapter 回调的最外层必须建立 telemetry failure boundary；不得捕获后改变 Spring AI 原始业务异常。

## 11. 安全设计

- API Key 用专用 secret holder，禁止 Lombok/data-class 自动字符串化。
- 日志使用事件 code 与枚举，不记录 HTTP headers/body、Content 或原异常 message。
- endpoint 启动校验拒绝生产非 loopback HTTP；重定向默认关闭，避免把 Key 转发到其他 host。
- transport 不通过系统代理时静默泄露 Key；代理支持若加入必须显式配置并安全评审。
- Starter 自身 metrics/traces 不包含 payload，防止 TM-019 递归外泄。
- 安全测试覆盖 TM-006、007、008、012、013、019。

## 12. 兼容策略

- 公共配置 key 和扩展接口遵循语义化版本；新增可选配置兼容，删除/改义需要主版本。
- `sdk-core` DTO 由 001 Schema 生成或以契约测试逐字段验证，不复制第二套语义。
- Spring AI adapter 独立版本矩阵覆盖 1.1.x 最低/最新 patch。
- 2.x 适配必须通过新兼容 Feature 或同 Feature 的显式主版本变更，不使用运行时反射猜测。
- 自动配置类名只承诺可用于 exclude；其 Bean 方法与内部类不是公共 API。

## 13. TDD 测试策略

实现采用纵向 tracer bullets，每个切片一个失败的公开行为测试，然后最小实现，再重构：

1. disabled starter has zero side effects；
2. completed ChatModel observation exports one schema-valid MODEL Span；
3. failed Tool preserves business exception and exports ERROR；
4. content disabled/redacted before queue；
5. bounded queue applies drop policy without blocking；
6. worker batches and retries identical bytes/key；
7. concurrent trace context remains isolated；
8. auto-configuration backs off and metadata is usable；
9. compatibility matrix and performance budget pass。

测试优先使用公共接口、Spring Boot `ApplicationContextRunner`、真实 serializer/queue、HTTP stub 和 Micrometer test registry。只在外部网络边界使用 fake transport；不 mock 内部 private collaborator。

## 14. 构建与 CI

- Maven Wrapper 作为仓库构建入口；
- 单元/集成/契约/兼容/基准 smoke 分层执行；
- 普通 PR 运行最低受支持与当前 patch；夜间任务可扩展矩阵；
- API signature、configuration metadata 和 001 fixture compatibility 纳入 CI；
- dependency convergence、secret scan 和日志 canary 失败阻止合并。

## 15. 迁移与回滚

该 Feature 新增客户端依赖，不修改服务端数据。回滚方式：设置 `springagentops.enabled=false` 或移除 Starter 依赖。公共配置发布后不得在同一主版本改义。

若观察适配导致兼容回归，可以禁用对应 adapter 而保留 core/exporter；不得通过关闭内容保护或改为业务线程同步上报来回滚。

## 16. 风险

| 风险 | 缓解 |
|---|---|
| Spring AI API 快速变化 | core/adapter 分离；稳定线矩阵；避免内部类型 |
| 端点故障耗尽内存 | 固定容量、丢弃策略、有界重试 |
| 内容在客户端泄露 | 默认不读取、队列前脱敏、fail closed、日志 canary |
| 队列丢弃破坏完整 Trace | completion 语义、丢弃指标、服务端容忍迟到/不完整 |
| 高基数指标反噬宿主 | 固定标签白名单 |
| shutdown 阻塞部署 | 有界等待、幂等关闭 |

## 17. Implementation Ready 条件

- 规格澄清、公共 API/配置/映射契约获批；
- Java/Boot/AI 兼容线和 Maven 选择获批；
- TDD 切片、测试名称和需求追踪完整；
- 安全、性能和故障隔离测试可执行；
- 无影响实现的未决问题。
