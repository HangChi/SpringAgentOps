# Spring Boot Starter 任务分解

- Feature ID：`002-spring-boot-starter`
- 状态：Implementation Ready
- 规则：每个实现任务与一个先失败的公开行为测试组成纵向 TDD 切片

## Phase 0：批准与构建

- [x] **T001** 批准支持线、Maven、多模块边界和公共扩展接口。需求：FR-ST-001、NFR-ST-COMPAT-001。证据：2026-07-21 维护者批准；机器契约校验 PASS。
- [x] **T002** 初始化 Maven Wrapper 与 core/spring-ai/starter 三模块，只建立编译和测试入口。依赖：T001。
- [x] **T003** 将 001 Schema/fixtures 接入 Java 契约测试。依赖：T002。需求：FR-ST-007。

## Slice 1：关闭时零副作用

- [x] **T010 RED** 编写 `DisabledStarterHasZeroSideEffectsTest`。需求：FR-ST-002、AC-ST-001。
- [x] **T011 GREEN** 实现最小自动配置条件与 configuration metadata。依赖：T010。
- [x] **T012 REFACTOR** 收口 package/API visibility 并运行 API signature check。

## Slice 2：MODEL Span

- [x] **T020 RED** 编写 completed ChatModel observation → 一个 schema-valid MODEL Span 的集成测试。需求：FR-ST-004、007。
- [x] **T021 GREEN** 实现 core record/serializer 与 ChatModel adapter 最小路径。依赖：T020。
- [x] **T022 REFACTOR** 消除 Spring AI 类型从 core 泄漏，加入缺失可选字段测试。

## Slice 3：TOOL 与错误隔离

- [x] **T030 RED** 编写 `FailedToolPreservesBusinessExceptionTest`。需求：FR-ST-005、NFR-ST-REL-001。
- [x] **T031 GREEN** 实现 Tool mapping 和最外层 telemetry failure boundary。依赖：T030。
- [x] **T032 REFACTOR** 统一 status/error mapping，不记录异常 message。

## Slice 4：内容安全

- [x] **T040 RED** 编写内容默认关闭与 secret canary 不进入 queue/log/metric 的测试。需求：FR-ST-012、SEC-ST-001、003。
- [x] **T041 GREEN** 实现 NOT_CAPTURED 与固定字段/正则 redactor 最小路径。依赖：T040。
- [x] **T042 RED→GREEN** 逐个加入 JSON Path、Header、Query 规则和 fail-closed 测试。需求：SEC-ST-002。
- [x] **T043 REFACTOR** 启动时编译规则并执行上限/性能测试。

## Slice 5：有界队列

- [x] **T050 RED** 编写容量 2 的 DROP_OLDEST、DROP_NEWEST 与 CLOSED 行为测试。需求：FR-ST-008、009。
- [x] **T051 GREEN** 实现有界非阻塞 queue 和固定标签指标。依赖：T050。
- [x] **T052 REFACTOR** 并发/竞态/property test，验证 size 不变量和无高基数标签。

## Slice 6：Batch、HTTP 与重试

- [x] **T060 RED** 编写按 Resource/Trace 组批并满足 001 上限的契约测试。需求：FR-ST-010。证据：`TraceBatchAssemblerContractTest` RED 编译失败。
- [x] **T061 GREEN** 实现 batch assembler、固定 serialization bytes 与 worker。依赖：T060。证据：`TraceBatchAssemblerContractTest` GREEN。
- [x] **T062 RED→GREEN** 编写/实现 GZIP 与相同 payload/Key 的 503、429、I/O 重试。需求：FR-ST-011。证据：`BatchRetryKeepsBytesAndKeyTest`。
- [x] **T063 RED→GREEN** 验证 207 和 400/401/409/413/415/500 为终态。需求：FR-ST-011。证据：`BatchTerminalResponseTest`。

## Slice 7：Trace Context

- [x] **T070 RED** 编写并发 context、parent 与无 context ID 生成测试。需求：FR-ST-006、AC-ST-010。证据：`ConcurrentTraceContextIsolationTest` 因 tracing 依赖与 tracer-aware 构造入口缺失而 RED。
- [x] **T071 GREEN** 实现 context extraction 与安全 ID generator。依赖：T070。证据：`ConcurrentTraceContextIsolationTest`、`SecureTelemetryIdGeneratorTest` GREEN。
- [x] **T072 REFACTOR** 加入 streaming completion、late root 与跨线程测试。证据：`ConcurrentTraceContextIsolationTest`、`TraceBatchAssemblerContractTest` GREEN。

## Slice 8：生命周期与扩展

- [x] **T080 RED→GREEN** 实现有界 flush、超时丢弃与幂等 close 测试。需求：FR-ST-013。证据：`ShutdownTimeoutIsBoundedTest` RED 编译失败后 GREEN。
- [x] **T081 RED→GREEN** 验证自定义 redactor/transport/id generator Bean back-off。需求：FR-ST-014。证据：`CustomBeansBackOffDefaultsTest`、`CompleteAutoConfigurationTest`。
- [x] **T082 RED→GREEN** 验证配置错误、HTTPS、redirect 与 API Key 泄露。需求：FR-ST-003、SEC-ST-003、004。证据：`StarterPropertiesValidationTest`、`HttpTraceTransportSecurityTest`、`SecretFreeDiagnosticsTest`。

## Slice 9：兼容、性能与文档

- [x] **T090** 运行 Spring AI 1.1.x 最低/最新 patch 兼容矩阵。需求：NFR-ST-COMPAT-001。证据：`SpringAiCompatibilityAcceptanceIT` 使用 Maven Wrapper 对 `1.1.0`、`1.1.7` 分别执行完整 reactor 测试；`.github/workflows/starter.yml` 固化同一矩阵。
- [x] **T091** 运行同步路径 JMH/等价基准和阻塞探针。需求：NFR-ST-PERF-001。证据：`SynchronousPathPerformanceAcceptanceIT`；2026-07-22 最终完整验收 10,000 样本 P95=16 µs、P99=46 µs，阻塞 transport 不阻塞业务线程。
- [x] **T092** 用 HTTP stub 验证 Quick Start 三场景。需求：AC-ST-002–005。证据：`QuickStartHttpStubAcceptanceIT` 3/3 PASS，覆盖 MODEL/OK、TOOL/ERROR 原异常保持、默认 `NOT_CAPTURED` 和 001 Schema。
- [x] **T093** 更新追踪矩阵、checklists 与发布兼容说明，执行全仓测试。证据：`.\mvnw.cmd --batch-mode --no-transfer-progress -Pstarter-acceptance verify` BUILD SUCCESS；普通测试 121 个、验收 IT 6 个、嵌套兼容矩阵 2 格；机器契约校验 PASS。
