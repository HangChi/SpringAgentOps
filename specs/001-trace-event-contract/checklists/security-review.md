# Trace Event Contract 安全评审

- Feature：`001-trace-event-contract`
- 评审日期：2026-07-21
- 结论：Contract 层覆盖通过；实现层验证项已保留给后续 Feature

| Threat | Contract 层控制与证据 | 后续实现必须验证 |
|---|---|---|
| TM-001 | OpenAPI 使用 Project API Key，错误响应禁止回显凭据。 | Key 哈希、吊销、TLS、Project 限流和日志 canary。 |
| TM-003 | `Idempotency-Key`、请求 digest、24 小时窗口和 Span 业务键/冲突语义已经固定。 | 并发重复投递、事务收敛和首次响应重放。 |
| TM-006 | `Content.state` 默认 `NOT_CAPTURED`；只有显式 `CAPTURED` 才允许 `value`。 | 默认配置、Project opt-in 和 UI/API 状态展示。 |
| TM-007 | 规格规定先执行 Project 脱敏，再进入 Repository、ContentStore 或 Outbox。 | Spy Repository 证明原文从未持久化。 |
| TM-008 | Resource 敏感字段大小写归一后拒绝；Error/Content 受限；公共错误不回显秘密。 | 结构化日志 denylist、异常路径和 secret canary 扫描。 |
| TM-009 | API Key 绑定 Project scope，业务键包含 `projectId`，不信任客户端路径作用域。 | 跨 Project 认证、Repository 查询和 IDOR 负向测试。 |
| TM-012 | Schema 与语义层限制批次数、Span 数、字段、单 Content、Content 总量；OpenAPI 固定压缩前后上限和 413。 | 流式解压上限、深度、超时、限流及 GZIP bomb 负载测试。 |
| TM-013 | Contract 规定 429/503、幂等重试边界和有限负载；Starter 队列实现不在本 Feature。 | Starter 有界队列、有限退避、丢弃指标和同步路径无网络。 |
| TM-019 | OTel 映射禁止把内容型属性作为普通 telemetry attribute，内容统一进入 Content 策略。 | Exporter 白名单和禁止内容/秘密断言。 |

## 评审结论

上述威胁在公共契约能够承担的范围内均有明确控制、错误边界和可追踪验证入口。表中“后续实现必须验证”的项目不是本 Feature 的 Contract Ready 阻塞项，但必须进入对应 Starter、Ingestion、Storage 和平台遥测 Feature 的验收测试。
