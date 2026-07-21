# SpringAgentOps 规格驱动开发设计草案

## 1. 项目定位

### 项目名称

**SpringAgentOps**

### 一句话介绍

面向 Spring AI 开发者、GitHub 开源项目维护者和企业 AI 团队的开源 Agent 可观测、评测与回归检查平台。

### 核心问题

AI 应用上线之后，开发团队通常难以回答以下问题：

1. Agent 实际执行了哪些步骤？
2. 调用了哪些模型和工具？
3. 为什么某个任务执行失败？
4. 修改 Prompt 后，效果是否提升或退化？
5. 新版本的成本、延迟和安全风险是否增加？
6. 如何在 Pull Request 合并前发现 AI 行为回归？

### 核心价值

SpringAgentOps 不负责创建新的 Agent 编排框架，而是负责：

> **观察 Agent、评测 Agent、比较 Agent、治理 Agent。**

------

# 2. SDD 方法选择

## 可选方案

### 方案 A：完全使用 Spec Kit 默认流程

```text
Constitution
    ↓
Specify
    ↓
Clarify
    ↓
Plan
    ↓
Tasks
    ↓
Implement
```

优点是工具成熟、AI 编码助手容易理解。

缺点是对 API 契约、架构决策和需求追踪的约束还不够强。

### 方案 B：完全自定义 SDD

自行定义 PRD、设计文档、ADR、任务和测试模板。

优点是自由度高。

缺点是维护成本高，也不容易与不同 AI Coding Agent 集成。

### 方案 C：增强型 Spec Kit

采用 Spec Kit 的工作流，同时增加：

- Architecture Decision Record
- OpenAPI 契约
- 数据库模型
- 威胁模型
- 需求—测试追踪矩阵
- 非功能需求检查
- Pull Request 规格一致性检查

## 推荐结论

采用 **方案 C：增强型 Spec Kit**。

整个开发过程遵循：

```text
Constitution
    ↓
Product Specification
    ↓
Feature Specification
    ↓
Clarification
    ↓
Architecture Plan
    ↓
API / Event / Data Contracts
    ↓
Task Breakdown
    ↓
Cross-artifact Analysis
    ↓
Test-first Implementation
    ↓
Specification Conformance Review
```

规格变更时，不直接修改代码，而是：

```text
修改规格
  ↓
分析受影响的架构、契约和测试
  ↓
更新实施计划
  ↓
修改代码
  ↓
验证代码仍满足规格
```

------

# 3. 项目宪法 Constitution

项目根目录必须维护：

```text
.specify/memory/constitution.md
```

建议写入以下不可违反的原则。

## 原则一：规格先于实现

任何功能必须先具备：

- 用户故事
- 功能需求
- 验收场景
- 非功能需求
- 边界和非目标

缺少规格时禁止生成业务代码。

## 原则二：模块化单体优先

第一阶段采用 Spring Boot 模块化单体，而不是微服务。

原因：

- 降低本地部署难度
- 降低贡献者理解成本
- 保证事务一致性
- 避免早期基础设施膨胀
- 后续可以按模块边界拆分

模块间不能直接访问其他模块的 Repository，只能通过应用服务、公开接口或领域事件通信。

## 原则三：契约优先

所有外部接口必须先定义契约：

- REST：OpenAPI
- Webhook：JSON Schema
- 遥测事件：Event Schema
- SDK：公共接口兼容规则

前后端开发必须以 OpenAPI 为共同事实源。

## 原则四：确定性评测优先

评测引擎首先采用：

- Exact Match
- JSON Schema
- Regex
- Tool Sequence
- Latency
- Token Usage
- Cost
- 自定义 Java Evaluator

LLM-as-a-Judge 只能作为可插拔评测器，不能成为唯一判断依据。

## 原则五：敏感数据默认不采集

Spring AI 可以采集模型、工具和向量检索相关的指标与 Trace，但工具调用参数和结果可能包含敏感信息，因此相关内容默认不应导出。SpringAgentOps 应继续保持“默认关闭内容采集、显式开启、采集前脱敏”的策略。

## 原则六：标准优先

遥测协议优先兼容 OpenTelemetry。

内部事件模型采用：

```text
OpenTelemetry 标准字段
          +
SpringAgentOps 扩展字段
```

OpenTelemetry 已经维护 GenAI、Agent、MCP、模型调用等相关语义约定，因此项目不应该设计完全封闭的私有 Trace 模型。

## 原则七：每项需求必须可验证

每个需求必须具有唯一编号，例如：

```text
FR-TRACE-001
NFR-PERF-001
SEC-DATA-001
```

每个编号必须能够追踪到：

```text
需求
 → 验收场景
 → API 或模块
 → 实现任务
 → 自动化测试
```

## 原则八：开源用户体验优先

任何核心功能都必须满足：

- Docker Compose 可以启动
- 本地可以使用 Ollama 或模拟模型运行
- Quick Start 不依赖付费云服务
- 示例项目可以直接运行
- 首次贡献不需要理解全部系统

------

# 4. 用户与使用场景

## Persona A：Spring AI 开发者

目标：

- 添加一个 Starter
- 自动上报模型和工具调用
- 在控制台查看 Trace
- 运行评测数据集
- 比较 Prompt 版本

典型流程：

```text
添加 Starter
  ↓
配置 endpoint 和 API key
  ↓
运行 Spring AI 应用
  ↓
自动采集 Observation
  ↓
在 React 控制台查看执行链路
```

## Persona B：GitHub 开源维护者

目标：

- 安装 GitHub App
- 在 PR 中运行 Agent 回归测试
- 阻止效果明显退化的改动合并
- 向贡献者展示可解释的评测结果

GitHub App 可以通过 Webhook 接收 Pull Request 等事件，并通过 Checks API 创建 Check Run、展示成功或失败结果。创建 Check Run 的写权限仅提供给 GitHub App，因此这一部分应采用正式 GitHub App，而不是普通 OAuth 登录。

## Persona C：企业 AI 团队

目标：

- 管理多个项目和环境
- 追踪成本、延迟和成功率
- 管理评测数据集
- 设置质量门禁
- 审计工具调用
- 私有化部署
- 控制成员权限

第一版只实现基础团队和项目隔离，不立即实现完整企业 IAM。

------

# 5. 产品能力地图

```text
SpringAgentOps
│
├── Application Integration
│   ├── Spring Boot Starter
│   ├── Java SDK
│   ├── REST Ingestion API
│   └── OpenTelemetry Adapter
│
├── Observability
│   ├── Trace Search
│   ├── Trace Detail
│   ├── Model Span
│   ├── Tool Span
│   ├── Retrieval Span
│   └── Token / Cost / Latency
│
├── Evaluation
│   ├── Dataset
│   ├── Test Case
│   ├── Evaluator
│   ├── Evaluation Run
│   ├── Baseline Comparison
│   └── Quality Gate
│
├── Prompt Management
│   ├── Prompt Definition
│   ├── Prompt Version
│   ├── Environment Binding
│   └── Version Comparison
│
├── GitHub Integration
│   ├── GitHub App
│   ├── Webhook
│   ├── PR Evaluation
│   ├── Check Run
│   └── Regression Report
│
└── Governance
    ├── Redaction
    ├── Tool Risk Level
    ├── Tool Allowlist
    ├── Audit Log
    └── Project Roles
```

------

# 6. MVP 范围

第一版必须坚持 **Trace-first**，先把最核心的数据闭环打通。

## MVP 包含

### M1：Spring AI 接入与 Trace

- Spring Boot Starter
- 自动生成或传播 Trace ID
- 采集 ChatModel 调用
- 采集 Tool Calling
- 采集 Token、耗时和异常
- REST 批量上报
- Trace 列表页面
- Trace 详情瀑布图
- 内容脱敏

### M2：数据集与批量评测

- 创建 Dataset
- 添加 Test Case
- 定义期望输出
- 运行 Evaluation
- 内置确定性 Evaluator
- 查看单条和总体结果
- 保存 Baseline

### M3：版本比较

- 比较两个 Evaluation Run
- 成功率变化
- 平均费用变化
- P95 延迟变化
- Tool 错误变化
- 回归案例列表

### M4：GitHub PR 检查

- 安装 GitHub App
- 接收 Pull Request Webhook
- 触发指定评测套件
- 创建 GitHub Check Run
- 输出回归报告
- 按质量门禁返回成功或失败

## MVP 不包含

- Agent 工作流编排器
- 拖拽式流程设计器
- 完整 MCP Gateway
- MCP Marketplace
- Kubernetes Operator
- SaaS 计费
- 自动修改生产代码
- 完整 SSO
- 多地域部署
- 自研向量数据库

------

# 7. 技术架构

## 总体架构

```text
┌──────────────────────────────────────────────┐
│                 React Console                │
│ Trace / Dataset / Evaluation / GitHub / Team │
└─────────────────────┬────────────────────────┘
                      │ REST + SSE
┌─────────────────────▼────────────────────────┐
│            Spring Boot Modular Monolith      │
│                                              │
│ Identity  Project  Ingestion  Trace          │
│ Dataset   Evaluation  Prompt  GitHub          │
│ Policy    Audit      Notification            │
└──────────┬───────────────┬───────────────────┘
           │               │
     MySQL 8.0+       Object Storage
           │
┌──────────▼───────────────────────────────────┐
│               Ingestion APIs                 │
│ REST / Java SDK / Spring Starter / OTLP      │
└──────────▲───────────────────────────────────┘
           │
┌──────────┴───────────────────────────────────┐
│ Spring AI Apps / CI Runners / Other Agents   │
└──────────────────────────────────────────────┘
```

## 架构形态

采用：

- Spring Boot
- Spring Modulith
- Spring Security
- Spring Data JPA
- MySQL 8.0+
- Flyway
- React
- TypeScript
- Vite
- TanStack Query
- OpenAPI 生成客户端
- Testcontainers
- Docker Compose

第一版不引入 Kafka。

异步任务采用：

```text
领域事件
  +
Transactional Outbox
  +
后台 Worker
```

这样既能保证可靠性，也不会增加本地部署负担。

## 数据存储

第一版：

- MySQL 8.0+ InnoDB 普通表：项目、评测、Prompt、GitHub 配置
- MySQL 8.0+ InnoDB 普通表：Trace 和 Span；数据库唯一约束保证跨时间幂等，Project/时间复合索引支撑有界查询与保留清理
- S3 兼容对象存储：大型输入输出和评测附件

后续提供：

```java
TraceStore
├── MySqlTraceStore
└── ClickHouseTraceStore
```

不要在 MVP 阶段强制要求 ClickHouse，但必须从接口层预留 Trace Store 扩展能力。

------

# 8. 后端模块设计

建议使用 package-by-feature，而不是传统 controller/service/repository 混放。

```text
backend/
└── src/main/java/io/springagentops/
    ├── identity/
    ├── project/
    ├── ingestion/
    ├── trace/
    ├── dataset/
    ├── evaluation/
    ├── prompt/
    ├── github/
    ├── policy/
    ├── audit/
    └── shared/
```

## ingestion

职责：

- 验证客户端 API Key
- 接收 Trace Batch
- 校验事件 Schema
- 执行敏感信息脱敏
- 幂等去重
- 发布 TraceReceived 事件

## trace

职责：

- 存储 Trace 和 Span
- 查询 Trace
- 构造执行树
- 计算 Token、费用和耗时
- 提供 Trace Detail API

## dataset

职责：

- 管理评测数据集
- 管理测试案例
- 管理输入和期望结果
- 导入与导出 JSONL

## evaluation

职责：

- 创建评测运行
- 调用目标 Agent Endpoint
- 执行 Evaluator
- 聚合评测指标
- 保存 Baseline
- 比较两个运行结果

## github

职责：

- 验证 Webhook 签名
- 管理 GitHub App Installation
- 处理 Pull Request 事件
- 创建 Evaluation Run
- 发布 Check Run
- 更新评测结论

## policy

职责：

- 内容采集策略
- 脱敏规则
- Tool 风险等级
- 质量门禁
- 项目级安全策略

------

# 9. 核心领域模型

```text
Organization
└── Project
    ├── Environment
    ├── ApiKey
    ├── Agent
    │   ├── AgentVersion
    │   └── PromptVersion
    │
    ├── Trace
    │   └── Span
    │
    ├── Dataset
    │   └── TestCase
    │
    ├── EvaluationSuite
    │   └── EvaluatorDefinition
    │
    ├── EvaluationRun
    │   └── EvaluationCaseResult
    │
    ├── QualityGate
    └── GitHubInstallation
```

## Trace

```text
Trace
- id
- projectId
- environmentId
- externalTraceId
- agentId
- agentVersion
- status
- startedAt
- endedAt
- durationMs
- inputTokens
- outputTokens
- estimatedCost
- metadata
```

## Span

```text
Span
- id
- traceId
- parentSpanId
- type
- name
- status
- model
- toolName
- startedAt
- endedAt
- input
- output
- error
- attributes
```

SpanType：

```text
AGENT
MODEL
TOOL
RETRIEVAL
EVALUATOR
CUSTOM
```

------

# 10. 前端信息架构

```text
/
├── projects
│   └──/:projectId
│      ├── overview
│      ├── traces
│      │   └──/:traceId
│      ├── datasets
│      │   └──/:datasetId
│      ├── evaluations
│      │   └──/:runId
│      ├── prompts
│      ├── integrations
│      │   └── github
│      └── settings
```

## 第一阶段核心页面

### Trace 列表

支持：

- 时间范围
- 状态
- Agent
- 模型
- Tool
- 最低耗时
- Trace ID

### Trace 详情

页面布局：

```text
顶部：状态、耗时、Token、费用、模型

左侧：Span 执行树
中间：时间瀑布图
右侧：选中 Span 的输入、输出、属性和错误
```

### Evaluation Run

展示：

- 总成功率
- 平均评分
- 平均费用
- P50/P95 延迟
- 失败案例
- 与 Baseline 的差异
- Quality Gate 结论

------

# 11. API 契约设计

## Trace 上报

```http
POST /api/v1/ingestion/traces:batch
```

请求：

```json
{
  "resource": {
    "serviceName": "customer-support-agent",
    "environment": "development"
  },
  "traces": [
    {
      "traceId": "01J...",
      "startedAt": "2026-07-20T10:00:00Z",
      "spans": []
    }
  ]
}
```

必须支持：

- Idempotency-Key
- GZIP
- 最大批次限制
- 部分成功响应
- Schema Version
- API Key 鉴权

## 创建评测

```http
POST /api/v1/projects/{projectId}/evaluation-runs
```

## 比较评测结果

```http
GET /api/v1/projects/{projectId}/evaluation-runs/compare
    ?baseline={baselineId}
    &candidate={candidateId}
```

## GitHub Webhook

```http
POST /api/v1/integrations/github/webhook
```

Webhook 必须验证：

- GitHub 签名
- Delivery ID
- Event Type
- Installation ID
- 重放攻击
- 幂等性

------

# 12. 第一项 Feature Specification 示例

## Feature

```text
001-trace-ingestion
```

## 用户故事

作为 Spring AI 开发者，我希望在添加 Starter 后自动上报模型和工具调用，这样我可以在控制台查看一次 Agent 请求的完整执行过程。

## 功能需求

### FR-TRACE-001

系统必须提供 Spring Boot Starter。

### FR-TRACE-002

Starter 必须自动采集 ChatModel Observation。

### FR-TRACE-003

Starter 必须采集 Tool Calling 的开始、结束、耗时和异常。

### FR-TRACE-004

Tool 参数和结果内容默认不得采集。

### FR-TRACE-005

开启内容采集时，数据必须先经过脱敏器。

### FR-TRACE-006

客户端必须支持批量、异步上报。

### FR-TRACE-007

上报失败不得阻塞宿主应用的模型请求。

### FR-TRACE-008

服务端必须按照 Trace ID 和 Span ID 幂等处理。

## 非功能需求

### NFR-PERF-001

遥测采集对宿主应用增加的同步延迟必须可以忽略，并通过性能测试验证。

### NFR-RELIABILITY-001

服务端暂时不可用时，客户端必须有限重试，并在队列满后按照配置丢弃数据，而不是拖垮业务应用。

### SEC-DATA-001

API Key 不得以明文形式写入日志。

### SEC-DATA-002

配置为敏感的 JSON Path、Header 和正则匹配内容必须在持久化前完成脱敏。

## 验收场景

### 场景一：正常模型调用

```gherkin
Given 一个已经配置 SpringAgentOps Starter 的 Spring AI 应用
When 应用完成一次 ChatModel 调用
Then 控制台应出现对应 Trace
And Trace 应包含模型名称、耗时和 Token 使用量
```

### 场景二：工具调用失败

```gherkin
Given Agent 调用了一个会抛出异常的 Tool
When Tool 调用结束
Then Trace 中应包含失败的 Tool Span
And Span 应记录异常类型
And 不应导致遥测客户端抛出业务异常
```

### 场景三：默认保护敏感内容

```gherkin
Given 开发者未开启内容采集
When Agent 调用包含密码字段的 Tool
Then Trace 中应显示 Tool 名称和执行状态
But 不应存储 Tool 参数和返回内容
```

------

# 13. SDD 仓库结构

```text
spring-agentops/
├── .specify/
│   ├── memory/
│   │   └── constitution.md
│   ├── templates/
│   └── scripts/
│
├── specs/
│   ├── 000-platform/
│   │   ├── vision.md
│   │   ├── domain-model.md
│   │   ├── architecture.md
│   │   ├── threat-model.md
│   │   └── glossary.md
│   │
│   ├── 001-trace-ingestion/
│   │   ├── spec.md
│   │   ├── clarification.md
│   │   ├── plan.md
│   │   ├── data-model.md
│   │   ├── quickstart.md
│   │   ├── tasks.md
│   │   ├── traceability.md
│   │   ├── checklists/
│   │   └── contracts/
│   │       ├── ingestion.openapi.yaml
│   │       └── trace.schema.json
│   │
│   ├── 002-trace-console/
│   ├── 003-evaluation-engine/
│   └── 004-github-regression/
│
├── adr/
│   ├── 0001-modular-monolith.md
│   ├── 0002-opentelemetry-event-model.md
│   ├── 0003-mysql-first-trace-store.md
│   └── 0004-transactional-outbox.md
│
├── backend/
├── frontend/
├── sdk/
│   ├── spring-agentops-api/
│   └── spring-agentops-spring-boot-starter/
├── examples/
│   └── spring-ai-demo-agent/
├── deploy/
│   └── docker-compose.yml
└── docs/
```

------

# 14. 每个 Feature 的 SDD 产物

每个功能目录必须包含：

## spec.md

只描述：

- 为什么做
- 谁使用
- 做什么
- 不做什么
- 验收条件

不得提前讨论 Controller、数据库表或具体框架。

## clarification.md

记录所有影响实现的决策，例如：

```text
Q：一个 Trace 是否允许跨多个服务？
A：MVP 允许接收相同 Trace ID 的多个服务 Span。

Q：客户端上报失败是否写本地磁盘？
A：MVP 不写磁盘，只使用有界内存队列。
```

## plan.md

描述：

- 技术架构
- 模块职责
- 数据流
- 错误处理
- 安全策略
- 测试策略
- 迁移和回滚方案

## contracts

包含：

- OpenAPI
- JSON Schema
- Event Schema
- SDK 公共接口

## tasks.md

任务不能写成“完成 Trace 功能”，而应是可单独验证的小任务：

```text
T001 定义 TraceBatch JSON Schema
T002 编写 Schema 校验失败测试
T003 实现 Ingestion Controller
T004 实现 Idempotency Repository
T005 编写重复上报集成测试
```

## traceability.md

```text
| Requirement  | Contract        | Task       | Test                         |
|--------------|-----------------|------------|------------------------------|
| FR-TRACE-001 | Starter API     | T010-T014  | StarterAutoConfigTest        |
| FR-TRACE-004 | Trace Schema    | T021       | ContentDisabledByDefaultTest |
| SEC-DATA-002 | Redaction Rules | T030-T034  | RedactionIntegrationTest     |
```

------

# 15. AI 编码执行规则

AI Coding Agent 每次只能执行一个已经批准的 Feature。

## AI 允许做的事

- 根据规格生成计划
- 从计划拆分任务
- 根据 API 契约生成代码
- 编写测试
- 检查需求覆盖
- 更新相关文档

## AI 禁止自行决定的事

- 添加规格外功能
- 引入新的基础设施
- 修改公共 API
- 改变数据库兼容策略
- 删除安全检查
- 修改项目宪法
- 将模块化单体拆成微服务

遇到未定义情况时，必须：

```text
停止编码
  ↓
记录 Clarification
  ↓
更新 Spec 或 Plan
  ↓
重新执行一致性分析
```

------

# 16. 质量关卡

## Gate 1：Specification Ready

必须满足：

- 没有 TBD
- 每个需求都有编号
- 每个需求可测试
- 明确非目标
- 没有技术实现泄漏到产品规格

## Gate 2：Architecture Ready

必须满足：

- 模块边界清楚
- 数据流完整
- 错误场景明确
- 安全风险明确
- ADR 已记录关键选择

## Gate 3：Contract Ready

必须满足：

- OpenAPI 校验通过
- Schema 校验通过
- 前端客户端可以生成
- 向后兼容策略明确

## Gate 4：Implementation Ready

必须满足：

- Tasks 可独立完成
- 每个任务关联需求
- 测试任务先于实现任务
- 不存在未决澄清项

## Gate 5：Merge Ready

必须满足：

- 单元测试通过
- 集成测试通过
- 架构测试通过
- API 契约测试通过
- 需求追踪完整
- Quick Start 验证通过
- 没有规格外实现

------

# 17. 测试策略

## 后端

- JUnit 5
- AssertJ
- Mockito
- Testcontainers
- ArchUnit
- Spring Modulith Test
- REST Assured
- WireMock

## 前端

- Vitest
- React Testing Library
- Playwright
- Mock Service Worker

## 契约测试

- OpenAPI Schema Validation
- SDK Compatibility Test
- Webhook Payload Fixtures
- Consumer-driven Contract Test

## AI 评测器测试

每种 Evaluator 必须包含：

- 正常案例
- 边界案例
- 非法输入
- 超时
- 不确定结果
- 模型响应格式错误
- 重试后仍失败

------

# 18. 开发里程碑

## Phase 0：项目基线

产物：

- Constitution
- Vision
- Glossary
- Architecture
- ADR
- CI
- Docker Compose
- Contributor Guide

## Phase 1：Trace Vertical Slice

完整打通：

```text
Spring AI Demo
  → Starter
  → Ingestion API
  → MySQL 8.0+
  → Trace API
  → React Trace 页面
```

这是第一个可发布版本的最小纵向切片。

## Phase 2：Evaluation Vertical Slice

完整打通：

```text
Dataset
  → Test Case
  → Agent Runner
  → Evaluator
  → Evaluation Result
  → React Report
```

## Phase 3：GitHub Regression

完整打通：

```text
Pull Request
  → Webhook
  → Evaluation Run
  → Baseline Comparison
  → Quality Gate
  → GitHub Check Run
```

## Phase 4：开源生态

- 插件式 Evaluator SDK
- 自定义 Trace Store
- Helm Chart
- MCP Tool 记录
- Prompt Registry
- 多语言 SDK

------

# 19. 第一个公开版本的成功标准

项目达到以下条件才发布 `v0.1.0`：

1. 示例 Spring AI 应用可以一键接入。
2. 用户可以查看完整模型和工具调用链路。
3. 用户可以创建至少一种评测数据集。
4. 用户可以运行确定性批量评测。
5. 用户可以比较 Baseline 和 Candidate。
6. GitHub App 可以在 PR 中发布检查结果。
7. Docker Compose 可以在全新环境启动。
8. Quick Start 可以在约十分钟步骤量内完成。
9. 所有核心需求都有自动化测试。
10. 至少准备 5 个适合新贡献者的 Good First Issue。

------

# 20. 推荐实施顺序

```text
000 Project Constitution
001 Trace Event Contract
002 Spring Boot Starter
003 Trace Ingestion
004 Trace Storage
005 Trace Query API
006 React Trace Console
007 Dataset Management
008 Evaluation Runner
009 Built-in Evaluators
010 Baseline Comparison
011 Quality Gate
012 GitHub App
013 PR Check Run
014 Security Hardening
015 Open-source Documentation
```

不要按照“后端全部完成，再做前端”的方式开发。

每一个 Feature 都应形成可运行的纵向切片：

```text
Specification
  → Contract
  → Backend
  → Frontend
  → Test
  → Documentation
```
