# ADR-0001：MVP 采用模块化单体

- 状态：Proposed
- 日期：2026-07-20
- 决策者：待项目维护者评审

## 背景

SpringAgentOps 同时包含 Ingestion、Trace、Dataset、Evaluation、Policy、GitHub、Identity 和 Audit 等能力。项目处于早期，需要本地易部署、事务一致、贡献者易理解，同时仍需清晰边界以支持未来演进。

## 决策

MVP 使用单个 Spring Boot 应用，并通过 Spring Modulith、package-by-feature 和架构测试形成模块化单体。

模块不得访问其他模块的 Repository；跨模块协作使用公开应用服务、接口或领域事件。MVP 不引入 Kafka，也不拆分独立部署服务。

## 理由

- Docker Compose 和本地调试更简单。
- Project、Ingestion、Trace 与 Outbox 可以保持本地事务。
- 减少网络故障、分布式追踪和部署编排的额外负担。
- 明确模块边界仍可为后续按压力拆分提供基础。

## 后果

正面：交付速度和可运维性更高，测试可覆盖完整纵向切片。

负面：高流量 Ingestion 与 Evaluation Worker 共享进程资源，需要线程池、队列和资源配额隔离；数据库仍是共同扩展瓶颈。

## 备选方案

- 立即采用微服务：早期复杂度与收益不匹配。
- 无边界传统单体：短期简单，但会导致领域耦合和未来不可拆分。

## 合规验证

- Spring Modulith 模块验证通过。
- ArchUnit 禁止跨模块 Repository 访问。
- 新基础设施或服务拆分必须先提交替代 ADR。
