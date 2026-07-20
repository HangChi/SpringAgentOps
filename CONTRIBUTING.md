# 贡献指南

感谢你参与 SpringAgentOps。项目采用规格驱动开发（SDD）：先明确可验证的行为与契约，再编写实现。当前仓库处于项目基线阶段，提交代码前请先确认对应 Feature 已通过评审。

## 开始之前

请先阅读：

1. [项目宪法](.specify/memory/constitution.md)
2. [平台产品需求文档](specs/000-platform/prd.md)
3. [平台架构](specs/000-platform/architecture.md)
4. 对应 `specs/<feature>/` 下的 `spec.md`、`clarification.md`、`plan.md` 和 `tasks.md`
5. [行为准则](CODE_OF_CONDUCT.md)与[安全策略](SECURITY.md)

发现规格冲突或缺失时，请先记录澄清，不要在代码中隐式选择一个答案。

## Feature 工作流

每个 Feature 使用独立目录：

```text
specs/NNN-feature-name/
├── spec.md
├── clarification.md
├── plan.md
├── data-model.md          # 涉及持久化时
├── quickstart.md          # 面向用户的纵向切片时
├── tasks.md
├── traceability.md
├── contracts/
└── checklists/
```

开发顺序固定为：

```text
需求规格
 → 澄清
 → 技术计划与 ADR
 → API / Event / Data 契约
 → 测试设计
 → 可验证任务
 → 实现
 → 规格一致性检查
```

### 1. Specification Ready

- 用户故事、目标、非目标和边界明确。
- 每个需求有唯一编号并可验证。
- 验收场景覆盖主路径、边界和关键失败路径。
- 产品规格不泄漏 Controller、表名等实现细节。
- 不存在影响实现的未决问题。

### 2. Architecture Ready

- 模块归属、跨模块接口和数据流明确。
- 安全、错误、并发、迁移和回滚策略明确。
- 关键且难以逆转的选择已形成 ADR。
- 方案与项目宪法、平台架构和威胁模型一致。

### 3. Contract Ready

- OpenAPI、JSON Schema 或 SDK 公共接口可自动校验。
- 版本与兼容策略明确。
- 示例、错误响应、上限和幂等语义完整。
- 消费者能够生成客户端或运行契约测试。

### 4. Implementation Ready

- `tasks.md` 中每个任务足够小且能独立验证。
- 测试任务先于或与实现任务配对。
- `traceability.md` 已连接 Requirement、Contract、Task 和 Test。
- 不存在未决澄清。

### 5. Merge Ready

- 单元、集成、架构、契约和相关端到端测试通过。
- Quick Start 已在干净环境验证（适用时）。
- 文档、契约和追踪矩阵随实现更新。
- 没有规格外功能、秘密、调试数据或跨模块 Repository 访问。

## 需求与任务编号

沿用明确前缀，例如：

```text
FR-TRACE-001       功能需求
NFR-PERF-001       非功能需求
SEC-DATA-001       安全需求
T001               Feature 内任务
```

禁止复用已删除编号。废弃需求应保留编号并说明替代项，避免追踪链断裂。

## 代码组织原则

- 后端使用 package-by-feature 和 Spring Modulith。
- 模块不得直接访问其他模块的 Repository。
- 外部 REST 先更新 OpenAPI；数据库变更使用 Flyway。
- Starter 的同步采集路径不得执行网络请求。
- 内容默认不采集，开启后必须先脱敏再持久化。
- 新基础设施、公共 API 破坏性变更或微服务拆分必须先有 ADR。

## 测试期望

- 后端：JUnit 5、AssertJ、Mockito、Testcontainers、REST Assured。
- 架构：Spring Modulith Test、ArchUnit。
- 前端：Vitest、React Testing Library、MSW、Playwright。
- 契约：OpenAPI/Schema 校验、Webhook fixtures、SDK 兼容测试。
- 每项需求至少关联一个自动化测试；确实无法自动化时，提供明确人工验收步骤。

不要只验证成功路径。幂等、重试、越权、脱敏、限额、取消、重启恢复和部分失败是本项目的核心行为。

## 提交与 Pull Request

提交应聚焦一个可评审目的。建议使用祈使语气描述，例如 `Define trace batch schema`，不要把无关格式化混入功能变更。

Pull Request 描述至少包含：

- 关联 Feature、需求和任务编号；
- 用户可见变化与非目标；
- 契约/数据迁移和兼容性影响；
- 安全与隐私影响；
- 测试证据和未验证项；
- 回滚方式；
- 文档与追踪矩阵更新。

若变更尚处于探索阶段，请明确标记 Draft，不要用临时代码替代待批准的规格。

## 文档和 ADR

文档使用 UTF-8 和 GitHub Flavored Markdown。平台级概念只定义一次，其他文档通过链接引用，避免复制后口径漂移。

Accepted ADR 不原地改写结论。改变决策应新增 ADR，并将旧 ADR 标为 Superseded。

## 安全问题

不要通过公开 Issue 或 Pull Request 报告尚未修复的漏洞、凭据或真实敏感数据。请遵循 [SECURITY.md](SECURITY.md) 的私密报告流程。
