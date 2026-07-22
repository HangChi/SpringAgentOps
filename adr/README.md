# Architecture Decision Records

ADR 记录跨 Feature、难以逆转或影响公共契约/部署的架构选择。

| ADR | 决策 | 状态 |
|---|---|---|
| [0001](0001-modular-monolith.md) | MVP 采用 Spring Boot 模块化单体 | Accepted |
| [0002](0002-opentelemetry-event-model.md) | Trace 模型优先映射 OpenTelemetry | Accepted |
| [0003](0003-mysql-first-trace-store.md) | MVP 使用 MySQL 8.0+ 普通 InnoDB 表实现 TraceStore 并保留替换接口 | Accepted |
| [0004](0004-transactional-outbox.md) | 可靠异步工作采用 Transactional Outbox + Worker | Accepted |

## 状态

- Proposed：等待架构评审。
- Accepted：已批准，约束后续实现。
- Deprecated：仍可能存在，但不建议新使用。
- Superseded：被新 ADR 替代，并必须链接替代记录。

ADR 一旦 Accepted 不直接改写结论；改变决策应新增 ADR 并标记替代关系。
