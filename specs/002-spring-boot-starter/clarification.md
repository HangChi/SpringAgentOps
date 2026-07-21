# Spring Boot Starter 澄清记录

- Feature ID：`002-spring-boot-starter`
- 状态：Accepted
- 更新日期：2026-07-21

## 已形成结论

### Q-001：为什么 Starter 先于 Ingestion？

**结论**：遵循平台推荐顺序，先固定生产者的采集、缓冲与公共配置，再由 `003-trace-ingestion` 实现已经批准的 HTTP 消费者行为。Starter 的集成测试使用内存传输和协议级 HTTP stub，不依赖真实服务端。

### Q-002：引入依赖后是否默认启用？

**结论**：否。`springagentops.enabled=false` 为安全默认值。显式启用后，缺少 endpoint、API Key、environment 或可解析的 service name 必须 fail fast；关闭状态忽略这些缺失值且零后台副作用。

### Q-003：队列中的最小单位是什么？

**结论**：不可变的 `CompletedSpanRecord`。Observation 结束后先规范化、脱敏并做单项上限检查，再非阻塞入队。worker 按 Resource/Trace 聚合并声明 `IN_PROGRESS` 或 `COMPLETE`；队列丢弃可能造成不完整 Trace，这是显式可观测的降级而非业务失败。

### Q-004：队列是否写本地磁盘？

**结论**：MVP 不写磁盘。只使用有界内存队列；进程崩溃可能丢失尚未导出的遥测。磁盘 spool 会引入秘密落盘、加密、清理和恢复语义，必须由后续独立 Feature 与威胁评审决定。

### Q-005：默认队列与批次参数是什么？

**结论**：队列容量 8192 个 completed spans；`DROP_OLDEST`；每批最多 50 个 Trace、512 个 Span；flush interval 5 s；关闭等待 2 s。任何批次仍受 001 的 100 Trace、5000 Span、单/总 Content 与请求体硬上限约束。

### Q-006：重试哪些失败？

**结论**：只自动重试连接/I/O 失败、429 和 503。每个已序列化批次绑定唯一 Idempotency-Key，重试保持未压缩字节完全相同。默认最多 3 次，500 ms 指数退避、5 s 上限和抖动，并尊重合法 `Retry-After`。400、401、409、413、415、207 以及普通 500 不整批自动重试。

### Q-007：内容何时脱敏？

**结论**：客户端在 Observation 线程内提取内容后立即执行有界脱敏，只有脱敏结果可以进入队列。为避免任意复杂规则拖慢业务，规则编译在启动时完成，单内容仍受 001 上限；无法安全处理时降级为 `NOT_CAPTURED` 并计数。服务端必须再次脱敏，不能信任客户端边界。

### Q-008：是否直接复用 Spring AI 的敏感内容 Observation 属性？

**结论**：不自动开启。Spring AI 默认不导出 Prompt/Completion 与工具参数/结果，Starter 保持这一默认，并通过自己的显式 capture 配置和受控提取路径构造 Content，防止内容绕过 001 的 Content 状态与脱敏策略。

### Q-009：如何映射 Observation 层级？

**结论**：ChatClient/外层有效 Observation 可作为 AGENT/root 上下文；ChatModel 映射 MODEL；Tool Calling 映射 TOOL。优先使用当前 Micrometer Trace Context 的 IDs 和 parent。只导出已结束 Span，流式 token 不产生增量更新。

### Q-010：首个兼容范围是什么？

**结论**：Java 21、Spring Boot 3.5.x、Spring AI 1.1.x。兼容矩阵至少覆盖支持线的最低与最新补丁。Spring AI 2.x 目前仍有里程碑版本和工具执行变化，不作为本 Feature 的兼容承诺；升级需单独兼容评审。

### Q-011：模块如何拆分？

**结论**：使用三个发布模块：`spring-agentops-sdk-core`（不依赖 Spring AI）、`spring-agentops-spring-ai`（Observation 适配）和 `spring-agentops-spring-boot-starter`（自动配置与依赖聚合）。项目实现采用 Maven Wrapper；同时提供 Maven/Gradle 消费示例。

### Q-012：哪些扩展点属于公共 API？

**结论**：仅稳定公开 `ContentRedactor`、`TraceTransport`、`TelemetryIdGenerator` 和配置属性。队列实现、batch assembler、HTTP client 和 Observation handler 类为内部 API；自动配置类名仅用于排除，不承诺其 Bean 方法。

### Q-013：如何处理配置中的 API Key？

**结论**：以字符序列读取并交给 transport header provider；配置对象禁止自动生成包含字段值的 `toString/equals/hashCode`，错误只引用属性名。测试必须扫描日志、Actuator、异常与快照。密钥轮换通过应用刷新/重启进入后续增强，本 Feature 不承诺动态刷新。

### Q-014：关闭时是否保证全部送达？

**结论**：不保证。正常关闭只在配置超时内 best-effort flush；之后丢弃并计数。Starter 的首要不变量是不能无限阻塞宿主生命周期。

## 标准与官方依据

- [Spring AI Observability](https://docs.spring.io/spring-ai/reference/observability/index.html)
- [Spring AI Tool Calling](https://docs.spring.io/spring-ai/reference/api/tools.html)
- [Spring Boot custom auto-configuration](https://docs.spring.io/spring-boot/reference/features/developing-auto-configuration.html)
- [001 Trace Event Contract](../001-trace-event-contract/spec.md)

## 批准记录

- 维护者已于 2026-07-21 确认 Java 21、Spring Boot 3.5.x、Spring AI 1.1.x、Maven Wrapper 与三模块边界。
- 若要求磁盘队列、动态密钥刷新、Spring AI 2.x 或额外框架适配，必须扩展范围并重新评审安全、兼容与任务计划。
