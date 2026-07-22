# SpringAgentOps 文档索引

本目录是项目文档入口。产品范围以平台级 [`prd.md`](../specs/000-platform/prd.md) 为准，工程约束以项目宪法为准，具体功能以各 `specs/<feature>/` 下的 Feature 规格为准。

## 平台基线

| 文档 | 用途 | 状态 |
|---|---|---|
| [Platform PRD](../specs/000-platform/prd.md) | 平台目标、用户、MVP、需求与发布标准 | Draft |
| [Platform Spec](../specs/000-platform/spec.md) | SDD 方法、技术设计草案、质量门与实施顺序 | Draft |
| [Vision](../specs/000-platform/vision.md) | 产品愿景、目标用户、目标与非目标 | Draft |
| [Architecture](../specs/000-platform/architecture.md) | 系统边界、模块、数据流、部署与质量属性 | Draft |
| [Domain Model](../specs/000-platform/domain-model.md) | 聚合、实体、关系、生命周期与不变量 | Draft |
| [Threat Model](../specs/000-platform/threat-model.md) | 资产、信任边界、威胁与缓解措施 | Draft |
| [Glossary](../specs/000-platform/glossary.md) | 统一产品和工程术语 | Draft |
| [Open Questions](open-questions.md) | 源文档冲突、未决事项和决策入口 | Open |

## 治理与协作

- [项目宪法](../.specify/memory/constitution.md)
- [贡献指南](../CONTRIBUTING.md)
- [行为准则](../CODE_OF_CONDUCT.md)
- [安全策略](../SECURITY.md)
- [ADR 索引](../adr/README.md)

## Feature 规格

| Feature | 目标 | 状态 |
|---|---|---|
| [001-trace-event-contract](../specs/001-trace-event-contract/spec.md) | 统一 Trace/Span 模型、OTel 映射、Schema、幂等与批量上报契约 | Accepted / Contract Ready |
| [002-spring-boot-starter](../specs/002-spring-boot-starter/spec.md) | Spring AI Observation 采集、有界队列、内容保护与异步上报 | Accepted / Implementation Ready |
| [003-trace-ingestion](../specs/003-trace-ingestion/spec.md) | Trace Batch 认证、校验、脱敏、幂等与部分成功边界 | Draft / Specification review |
| [004-trace-storage](../specs/004-trace-storage/spec.md) | MySQL TraceStore、ContentStore、并发幂等与有界保留清理 | Draft / Specification review |
| [005-trace-query-api](../specs/005-trace-query-api/spec.md) | Trace 列表、详情、Content 按需加载与 Project 隔离查询 | Implemented / Contract Validated |
| [006-react-trace-console](../specs/006-react-trace-console/spec.md) | Trace 列表、执行树、瀑布图与按需 Content 交互 | Draft / Specification review |
| [007-dataset-management](../specs/007-dataset-management/spec.md) | Dataset 版本、Test Case、JSONL 导入导出与不可变性 | Draft / Specification review |
| [008-evaluation-runner](../specs/008-evaluation-runner/spec.md) | Evaluation Suite、异步 Run、恢复、取消与 Agent endpoint 安全 | Draft / Specification review |
| [009-built-in-evaluators](../specs/009-built-in-evaluators/spec.md) | 九类确定性 Evaluator、结果契约与版本化 | Draft / Specification review |
| [010-baseline-comparison](../specs/010-baseline-comparison/spec.md) | Baseline channel、同版本比较、指标与 Case 差异 | Draft / Specification review |
| [011-quality-gate](../specs/011-quality-gate/spec.md) | 版本化质量规则、确定结论与可解释失败 | Draft / Specification review |
| [012-github-app](../specs/012-github-app/spec.md) | GitHub App 安装、仓库绑定、Webhook 验签与 Delivery 幂等 | Draft / Specification review |
| [013-pr-check-run](../specs/013-pr-check-run/spec.md) | PR 触发、Evaluation 编排与 GitHub Check Run 结果 | Draft / Specification review |
| [014-security-hardening](../specs/014-security-hardening/spec.md) | 身份、Project/RBAC、API Key、策略、审计与安全发布门 | Draft / Security review |
| [015-open-source-documentation](../specs/015-open-source-documentation/spec.md) | Compose、Quick Start、运维、贡献、发布与 docs-as-code | Draft / Specification review |

## 事实源优先级

发生冲突时按以下顺序处理：

1. 已批准的项目宪法；
2. 已接受的 ADR 与已发布的契约；
3. 已批准的 Feature Specification；
4. 平台 PRD；
5. 平台架构与领域模型；
6. 设计草案和讨论记录。

任何冲突不得在代码中隐式解决。应先记录到 `docs/open-questions.md` 或 Feature 的 `clarification.md`，完成评审后再更新受影响产物。

## 文档状态

- **Draft**：内容可供讨论，不授权实现。
- **Proposed**：形成明确方案，等待维护者批准。
- **Accepted**：已批准，可作为实现约束。
- **Superseded**：已被新文档替代，并保留历史链接。
