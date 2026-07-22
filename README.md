# SpringAgentOps

面向 Spring AI 开发者、GitHub 开源项目维护者和企业 AI 团队的开源 Agent 可观测、评测与回归检查平台。

> [!IMPORTANT]
> 项目仍处于纵向切片开发阶段。Trace Ingestion、MySQL Trace Storage、Trace Query API、Dataset Management 与 Evaluation Runner 已有可验证的后端实现；查询、Dataset 和 Evaluation 入口在宿主应用未提供对应 Project authorizer 时默认拒绝全部访问，尚不是完整生产发行版。

SpringAgentOps 不创建新的 Agent 编排框架。它关注 Agent 上线后的工程问题：还原执行链路、定位失败、重复评测、比较版本，并在 Pull Request 合并前识别质量、延迟、成本和安全回归。

## 核心能力

- **可观测性**：采集并查询 Agent、模型、工具与检索 Span，展示执行树和时间瀑布图。
- **评测**：管理 Dataset、Test Case、Evaluation Suite，并运行确定性 Evaluator。
- **版本比较**：比较 Baseline 与 Candidate 的成功率、评分、成本、延迟和失败案例。
- **GitHub 回归检查**：通过 GitHub App 在 Pull Request 中发布 Quality Gate 结果。
- **治理**：默认不采集内容，支持持久化前脱敏、项目隔离、角色权限与审计。

## MVP 路线

```text
M1 Trace 接入与可视化
  → M2 Dataset 与批量评测
  → M3 Baseline、Comparison 与 Quality Gate
  → M4 GitHub Pull Request 回归检查
```

第一条纵向切片将打通：

```text
Spring AI Demo
  → Spring Boot Starter
  → Ingestion API
  → MySQL 8.0+
  → Trace Query API
  → React Trace Console
```

## 架构概览

- 后端：Spring Boot 模块化单体、Spring Modulith、Spring Security、Spring Data JPA
- 前端：React、TypeScript、Vite、TanStack Query
- 存储：MySQL 8.0+（InnoDB）；大型内容通过可替换的对象存储接口管理
- 集成：Spring Boot Starter、Java SDK、REST Ingestion API、OpenTelemetry 语义约定
- 异步处理：领域事件、Transactional Outbox、后台 Worker
- 契约：OpenAPI、JSON Schema、事件 Schema
- 验证：JUnit 5、Testcontainers、ArchUnit、Vitest、Playwright、契约测试

后端模块采用 package-by-feature，并禁止模块直接访问其他模块的 Repository。详细设计见[平台架构](specs/000-platform/architecture.md)。

## 规格驱动开发

项目采用增强型 Specification-Driven Development：

```text
产品规格 → Feature 规格 → 澄清 → 技术计划 → 契约
        → 测试设计 → 任务拆分 → 实现 → 规格一致性检查
```

每个 Feature 必须具有独立的需求编号、验收场景、契约、任务、测试和追踪矩阵。首个 Feature 为 `001-trace-event-contract`；在其契约获批之前，不开发依赖该契约的业务代码。

## 文档导航

- [平台 PRD](specs/000-platform/prd.md)：产品目标、用户、MVP、功能与非功能需求
- [平台规格设计草案](specs/000-platform/spec.md)：SDD 方法、技术草案、质量门和实施顺序
- [001 Trace Event Contract](specs/001-trace-event-contract/spec.md)：Trace/Span 模型、OpenTelemetry 映射与批量上报契约
- [002 Spring Boot Starter](specs/002-spring-boot-starter/spec.md)：Spring AI Observation 采集、有界队列、内容保护与异步上报规格
- [003 Trace Ingestion](specs/003-trace-ingestion/spec.md)：认证、校验、脱敏、幂等与批量写入
- [004 Trace Storage](specs/004-trace-storage/spec.md)：MySQL 写模型、ContentStore、Outbox 与保留清理
- [005 Trace Query API](specs/005-trace-query-api/spec.md)：Project-scoped 列表、详情、按需 Content 与 OpenAPI 3.1.1
- [006 React Trace Console](specs/006-react-trace-console/spec.md)：URL 过滤、执行树/瀑布同步、移动端 inspector 与按需 Content
- [007 Dataset Management](specs/007-dataset-management/spec.md)：Project-scoped Dataset、不可变 Version 与原子 JSONL 导入导出
- [008 Evaluation Runner](specs/008-evaluation-runner/spec.md)：Suite revision、持久化异步 Run、租约恢复、取消、预算与 Agent endpoint 安全
- [009 Built-in Evaluators](specs/009-built-in-evaluators/spec.md)：九类确定性评估器、版本化 Registry、安全 details 与 Suite/Run 快照集成
- [010 Baseline Comparison](specs/010-baseline-comparison/spec.md)：命名 Baseline、六类确定性指标、逐 Case 差异与不可变比较结果
- [项目宪法](.specify/memory/constitution.md)：不可绕过的工程原则
- [平台文档索引](docs/README.md)：Vision、架构、领域模型、威胁模型、术语和 ADR
- [贡献指南](CONTRIBUTING.md)：Feature 工作流与质量门
- [安全策略](SECURITY.md)：漏洞报告与敏感数据边界

## 当前状态

Milestone 0、`001` Contract Ready、项目宪法与 ADR-0001 已获批；`002 Spring Boot Starter` 已达到 Implementation Ready。`003`、`004` 已实现后端写入/存储能力，`005` 已完成查询 API，`006` 已完成 React Trace Console，`007` 已完成 Dataset 管理纵向切片，`008` 已完成 Evaluation Runner，`009` 已完成九类内置确定性 Evaluator 与 Runner 集成，`010` 已完成命名 Baseline 与不可变比较；`011–015` 仍保持 Draft。Docker Compose 属于 015，License 仍需维护者显式决策。

> [!NOTE]
> PRD 建议采用 Apache License 2.0，但许可证属于维护者需要显式确认的法律选择，因此当前仓库尚未创建 `LICENSE`。
