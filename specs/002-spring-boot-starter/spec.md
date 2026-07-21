# Feature Specification：Spring Boot Starter

- Feature ID：`002-spring-boot-starter`
- 状态：Accepted（Implementation Ready）
- 目标版本：v0.0.1
- 负责人：项目维护者
- 创建日期：2026-07-21
- 批准日期：2026-07-21
- 依赖：项目宪法、ADR-0002、`001-trace-event-contract`

## 1. 目的

让 Spring AI 开发者只需引入一个 Spring Boot Starter 并提供少量配置，就能在不影响宿主业务请求的前提下，把 ChatModel 与 Tool Calling 的已结束遥测异步转换并上报为 `001-trace-event-contract`。

该 Feature 只负责宿主进程内的采集、规范化、内容保护、有界缓冲和 HTTP 导出，不实现服务端接收、认证校验、持久化、查询或控制台。

## 2. 用户故事

作为 Spring AI 开发者，我希望添加 Starter 后自动获得模型和工具调用 Trace，从而无需在每个业务调用点手写遥测代码。

作为宿主应用维护者，我希望遥测端点故障、队列满或载荷无效时业务调用仍然正常完成，并能通过低基数指标发现遥测丢失。

作为安全负责人，我希望内容默认不采集，显式开启后在离开调用线程前完成客户端脱敏，且 Project API Key 永不进入普通日志或指标。

## 3. 范围

### 3.1 包含

- 独立 Starter 依赖与 Spring Boot 自动配置；
- Spring AI ChatModel Observation → MODEL Span；
- Spring AI Tool Calling Observation → TOOL Span；
- Micrometer Trace 上下文与 W3C Trace Context 兼容传播；
- `001` Trace/Span/Content 模型的规范化与序列化；
- 有界内存队列、批量、GZIP、异步 HTTP 导出；
- 请求级 Idempotency-Key 与安全重试；
- 默认关闭内容采集和客户端脱敏；
- Starter 自身的低基数指标、配置元数据与诊断信息；
- Spring AI 稳定版本兼容测试矩阵。

### 3.2 非目标

- 实现 Ingestion API、Project API Key 服务端校验或限流；
- 实现 Trace/Span 幂等落库、PostgreSQL、ContentStore 或 Outbox；
- 实现 Trace Query API、Console、Dataset 或 Evaluation；
- 提供原生 OTLP receiver/exporter；
- 拦截任意第三方 Agent 框架或自定义业务方法；
- 将未结束的流式 token 增量作为 Span 更新发送；
- 在 MVP 中提供磁盘队列或进程重启后的客户端队列恢复；
- 自动降级事件 Schema 主版本。

## 4. 功能需求

### FR-ST-001：独立 Starter

系统必须提供可由 Spring Boot 应用独立引入的 `spring-agentops-spring-boot-starter`，并将 Spring AI 适配层与不依赖 Spring AI 的导出核心隔离。

### FR-ST-002：显式启停

Starter 必须通过 `springagentops.enabled` 启用和关闭，默认值为 `false`。关闭时不得创建采集 listener、队列线程或网络客户端。

### FR-ST-003：配置

启用时必须支持并校验：服务端地址、Project API Key、Environment、Service Name、批次 Trace/Span 上限、上报间隔、队列容量、队列满策略、GZIP、重试、关闭等待时间、内容采集开关和脱敏规则。

### FR-ST-004：ChatModel 采集

Starter 必须从 Spring AI 已完成的 ChatModel Observation 产生一个 MODEL Span，包含标识、时间、状态、模型、Token 使用量和允许的低基数属性；缺失的可选元数据不得导致业务调用失败。

### FR-ST-005：Tool Calling 采集

Starter 必须从已完成的 Tool Calling Observation 产生 TOOL Span，记录工具名、开始/结束时间、状态和异常类型。业务异常可以被记录，但 Starter 不得吞掉、替换或再次抛出该异常。

### FR-ST-006：Trace 上下文

Starter 必须优先复用有效的 Micrometer/OpenTelemetry Trace 与 Span 标识，并保持父子关系。没有活动上下文时必须创建新的非全零小写 Trace/Span ID；不同并发调用不得串线。

### FR-ST-007：契约映射

所有导出负载必须满足 `001-trace-event-contract` v1.0.0。适配层不得把 Spring AI 内部对象直接暴露到公共事件模型，未知或不可安全表示的字段必须忽略并记录低基数诊断计数。

### FR-ST-008：有界队列

已结束 Span 必须先转换成不可变、已脱敏的内部记录，再写入有界内存队列。队列容量必须可配置且大于零，不得因端点故障无限增长。

### FR-ST-009：队列满策略

队列满时必须按配置执行 `DROP_OLDEST` 或 `DROP_NEWEST`，默认 `DROP_OLDEST`。每次丢弃必须增加带 `policy` 与 `reason` 标签的计数器，但不得把 Trace ID、Project Key 或内容作为标签。

### FR-ST-010：异步批量导出

专用后台 worker 必须按上报间隔或批次阈值取出数据，以 001 上限为硬边界按 Resource 和 Trace 分组，并通过 HTTP 异步上报。业务调用线程不得执行 DNS、连接、压缩或 HTTP I/O。

### FR-ST-011：GZIP 与安全重试

启用 GZIP 时必须发送 `Content-Encoding: gzip`。每个已序列化批次生成一个 Idempotency-Key；I/O 失败、429 或 503 重试必须复用完全相同的未压缩字节和 Key。400、401、409、413、415、207 不得自动重试整个批次。

### FR-ST-012：内容保护

模型输入/输出、工具参数/结果默认映射为 `NOT_CAPTURED`。只有显式开启后才能构造 `CAPTURED`，且内容必须先经过配置的客户端脱敏链，再进入队列；服务端仍需在持久化前再次执行 Project 脱敏策略。

### FR-ST-013：生命周期

应用正常关闭时 Starter 可以在配置的关闭等待时间内尝试 flush；超时后必须停止 worker 并记录丢弃指标，不得无限阻塞关闭。异常终止不保证内存队列恢复。

### FR-ST-014：可替换扩展点

应用必须能够以自定义 Bean 替换内容脱敏器、导出传输和时钟/ID 生成器，用于安全策略、测试和未来协议适配；自动配置在用户提供等价 Bean 时必须 back off。

### FR-ST-015：诊断与配置元数据

Starter 必须生成 Spring Boot configuration metadata，并公开不含秘密的启用状态、队列容量、队列使用量、导出/重试/丢弃计数和最后失败类别。任何配置对象的字符串表示不得包含 API Key。

## 5. 安全需求

### SEC-ST-001

内容采集默认关闭；显式开启不得自动开启 Spring AI 自身可能导出敏感内容的全局 Observation 属性。

### SEC-ST-002

客户端脱敏必须发生在内容进入异步队列之前；固定字段名匹配大小写不敏感，并支持 JSON Path、Header 名、Query 参数名和正则规则。

### SEC-ST-003

Project API Key 不得出现在日志、异常消息、指标、Actuator 输出、配置对象 `toString()`、线程名或测试快照中。

### SEC-ST-004

生产模式下非 loopback 的明文 HTTP endpoint 必须拒绝启动；HTTPS 证书校验默认开启且不得由普通配置静默关闭。

### SEC-ST-005

Starter 自身遥测只允许白名单元数据，不得递归导出 Prompt、模型输出、工具参数/结果或认证 Header。

## 6. 非功能需求

### NFR-ST-PERF-001

同步采集路径不得执行网络、GZIP、阻塞等待或磁盘 I/O。关闭内容采集时，相对仅启用 Spring AI Observation 的基线，Starter 增量开销目标为 P95 ≤ 1 ms、P99 ≤ 5 ms，并通过可重复基准验证。

### NFR-ST-REL-001

除 JVM 无法继续运行的错误外，Starter 内部的映射、序列化、排队和调度失败不得改变宿主业务方法的返回值或异常。

### NFR-ST-REL-002

重试必须有最大次数、最大退避和随机抖动；默认最多重试 3 次，初始退避 500 ms，最大退避 5 s，并优先遵守合法 `Retry-After`。

### NFR-ST-COMPAT-001

首个实现基线为 Java 21、Spring Boot 3.5.x 和 Spring AI 1.1.x。必须在最低与最新受支持补丁版本上执行兼容测试；Spring AI 2.x 里程碑版本不属于本 Feature 承诺。

### NFR-ST-TEST-001

每项需求必须至少关联一个通过公共接口观察行为的自动化测试；实现按单个纵向行为执行 Red → Green → Refactor，不得以一次性批量测试替代逐步反馈。

## 7. 验收场景

### AC-ST-001：关闭时零副作用

Given 应用引入 Starter 且未设置 `springagentops.enabled=true`，When 应用启动并调用 ChatModel，Then 不创建导出 worker、不发起网络请求且业务结果不变。

### AC-ST-002：正常模型调用

Given Starter 已启用且使用内存测试传输，When ChatModel Observation 正常结束，Then 产生满足 001 Schema 的 MODEL Span，并保留模型、时间、状态与 Token 数据。

### AC-ST-003：工具失败不被遥测改变

Given Tool 抛出业务异常，When Tool Observation 结束，Then 产生 ERROR TOOL Span，同时调用方仍收到原异常实例或等价框架语义。

### AC-ST-004：默认不采集内容

Given 未开启内容采集，When 模型与工具处理包含密码的输入，Then 导出负载只包含 `NOT_CAPTURED`，队列、日志和指标中不存在原文。

### AC-ST-005：客户端先脱敏

Given 开启内容采集并配置固定字段与正则规则，When Observation 包含匹配秘密，Then 测试队列只观察到不可逆替换后的 CAPTURED 内容。

### AC-ST-006：同步路径无网络

Given 传输端点阻塞或不可达，When 业务线程完成 Observation，Then 业务线程只执行有界非阻塞入队且延迟目标通过，所有网络行为发生在 worker 线程。

### AC-ST-007：队列满

Given 容量为 2 且策略为 DROP_OLDEST，When 连续加入 3 个已结束 Span，Then 最旧项被丢弃、业务线程不阻塞且丢弃指标增加 1。

### AC-ST-008：幂等重试

Given 首次 HTTP 调用返回 503，When worker 重试，Then 两次请求使用相同 Idempotency-Key 和未压缩 payload；达到上限后停止重试。

### AC-ST-009：部分成功不整批重试

Given Ingestion 返回 207，When worker 处理响应，Then 记录 item 结果指标但不自动重放原始整批。

### AC-ST-010：上下文隔离

Given 两个并发 Spring AI 调用具有不同 Trace Context，When 它们产生 MODEL/TOOL Span，Then 每个 Span 只关联自己的 Trace 和正确父 Span。

### AC-ST-011：安全配置失败

Given Starter 已启用但缺少 API Key，或生产模式使用非 loopback HTTP endpoint，When 应用启动，Then 以不包含秘密的可操作配置错误失败。

### AC-ST-012：优雅关闭有界

Given 队列尚有数据且端点无响应，When 应用关闭，Then Starter 在关闭超时内结束，并将未导出数量记录为丢弃指标。

## 8. 完成标准

- Specification、Architecture、Contract、Implementation Ready Gate 获批；
- 公共 API、配置和 Observation 映射契约可自动验证；
- 任务以纵向 TDD 切片排列并全部可追踪；
- 兼容矩阵、安全与性能测试设计完整；
- Quick Start 可在无真实服务端的测试传输模式演示；
- 本 Feature 获批前不编写生产实现。
