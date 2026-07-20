# SpringAgentOps 领域模型

- 状态：Draft
- 目标版本：v0.1.0

本文定义概念边界和业务不变量，不等同于数据库表设计。字段类型、索引和迁移由具体 Feature 的 `data-model.md` 决定。

## 1. 领域关系

```text
Organization
└── Project
    ├── Environment
    ├── ProjectMember
    ├── ApiKey
    ├── Agent ── AgentVersion / PromptVersion
    ├── Trace ── Span
    ├── Dataset ── DatasetVersion ── TestCase
    ├── EvaluationSuite ── EvaluatorDefinition
    ├── EvaluationRun ── EvaluationCaseResult
    ├── Baseline
    ├── QualityGate
    ├── GitHubInstallation / RepositoryBinding
    ├── RetentionPolicy / RedactionPolicy
    └── AuditRecord
```

所有业务资源必须能解析到一个 Project。跨 Project 引用默认非法。

## 2. 聚合与不变量

### Organization / Project

`Organization` 是 Project 的管理边界；MVP 是否允许单用户自动创建默认 Organization 尚待身份 Feature 确认。

`Project` 是数据隔离、授权、API Key、安全策略和保留策略的基本边界。

不变量：

- Project 标识全局唯一，归档后不可接收新数据或启动新评测。
- Environment 名称在 Project 内唯一；初始建议值为 development、testing、staging、production。
- 任何资源访问必须同时验证主体权限与 Project 归属。

### ProjectMember

成员将 User 与 Project 角色关联。角色为 OWNER、MAINTAINER、DEVELOPER、VIEWER；一个 Project 必须始终至少保留一个 OWNER。

### ApiKey

API Key 用于机器到 Ingestion API 的认证，不用于浏览器会话。

不变量：

- 原始 Key 只在创建时展示一次；持久化仅保存标识前缀、安全哈希、状态和元数据。
- Key 属于一个 Project，可限制 Environment；吊销后不可恢复。
- 日志、审计摘要和错误响应不得包含可用明文 Key。

### Agent / AgentVersion / PromptVersion

`Agent` 表示被观察或评测的逻辑应用。版本记录执行结果所需的稳定标识，避免比较时只依赖可变显示名称。Prompt 管理不是 v0.1.0 的独立交付目标，但 Trace/Evaluation 可以记录外部 Prompt Version 标识。

### Trace

`Trace` 表示一次端到端 Agent 执行，可包含来自多个服务的 Span。

核心属性：内部 ID、Project、Environment、External Trace ID、Service/Agent/Version、状态、开始/结束时间、耗时、Token、估算费用、Schema Version 和 Metadata。

不变量：

- `(projectId, externalTraceId)` 唯一标识一条逻辑 Trace。
- 聚合状态、时间和 Token/费用由 Span 派生或经明确规则更新。
- Trace 元数据可在保留期内存在；敏感内容使用更短周期并与元数据分离。

### Span

Span 类型至少为 AGENT、MODEL、TOOL、RETRIEVAL、EVALUATOR、CUSTOM。核心属性包括 Span ID、Parent Span ID、Trace、类型、名称、状态、模型/工具、时间、输入/输出引用、错误和 Attributes。

不变量：

- `(traceId, externalSpanId)` 唯一；重复上报不得创建副本。
- Parent Span 缺失时可以暂存为未解析关系，以支持乱序/跨服务上报；最终展示必须明确 orphan 状态。
- 内容未采集与采集后为空是不同状态，UI 和 API 必须区分。
- 敏感内容只能引用已经脱敏的 Content 对象。

### Dataset / DatasetVersion / TestCase

`Dataset` 是可演进的逻辑集合，`DatasetVersion` 是评测可复现边界，`TestCase` 属于一个 Version。

不变量：

- 已被 Evaluation Run 引用的 DatasetVersion 不可原地修改。
- Test Case 至少包含名称、输入、期望输出、Metadata、Tags 和启用状态。
- JSONL 导入必须以行级错误报告保证可定位；是否原子提交由 Feature 澄清。

### EvaluationSuite / EvaluatorDefinition

Suite 绑定 DatasetVersion、目标 Agent Endpoint、Evaluator 列表、执行参数、并发与超时。创建 Run 时必须形成不可变快照，后续修改 Suite 不影响历史结果。

Evaluator 输出统一为状态（PASS/FAIL/ERROR）、Score、Reason 和 Details，并记录类型、版本和参数。

### EvaluationRun / EvaluationCaseResult

Run 生命周期：

```text
PENDING → RUNNING → COMPLETED
                  ↘ FAILED
PENDING/RUNNING ─→ CANCELLED
```

不变量：

- Run 固定引用一个 DatasetVersion 和 Suite 快照。
- 单个 Case 失败只影响该结果与聚合，不自动终止 Run。
- 每个 Case 保存 Agent 输出摘要、Trace ID、Evaluator 结果、Token、耗时、费用和错误。
- 终态不可回到运行态；恢复策略不得产生重复 Case 结果。

### Baseline / Comparison

`Baseline` 是 Project/评测上下文中指向已完成 Run 的命名引用。`Comparison` 可以计算或持久化，但必须保留 Baseline、Candidate 和计算规则版本。

不变量：

- 只有 COMPLETED Run 可以成为 Baseline。
- Baseline 与 Candidate 必须使用相同 DatasetVersion；否则结果为 Not Comparable，不得输出误导性差异。

### QualityGate

Quality Gate 是有版本的规则集合。规则可约束成功率、评分、费用、P95 延迟、安全评测和核心案例。

结论为 PASSED、FAILED、NOT_EVALUATED。FAILED 必须携带失败规则、阈值与实际值；执行错误不能伪装成质量回归。

### GitHubInstallation / RepositoryBinding

Installation 表示 GitHub App 安装，Binding 将 Repository、Project、Evaluation Suite、分支/路径触发规则关联。

Webhook Delivery ID 在保留期内唯一，重复投递不得创建重复 Run。敏感安装凭据与业务元数据分离保存。

### Policy 与 AuditRecord

`RedactionPolicy`、`RetentionPolicy` 和采集开关属于 Project。策略变更必须写入不可由普通用户修改/删除的 AuditRecord。

AuditRecord 至少包含操作类型、操作者、时间、目标资源及前后摘要；摘要本身必须避免泄露秘密。

## 3. 生命周期与删除

- Project 和 Dataset 优先归档而非硬删除。
- Trace 元数据默认建议保留 30 天，内容 7 天；具体值可按 Project 配置。
- 删除 Trace 时同步删除关联 Content；Evaluation 摘要仍可查询。
- Evaluation Run 与 AuditRecord 默认长期保存，后续如引入删除能力必须另行建模合规要求。
- GitHub Delivery 默认建议保留 30 天，用于幂等和审计。

## 4. 待 Feature 固化的规则

Trace 完成判定、Span 状态枚举、费用币种/价格版本、Metadata 限制、Dataset 导入原子性、Baseline 唯一范围和软删除唯一键处理均不得直接从本文推导实现，应在对应 Feature 中澄清并形成契约。
