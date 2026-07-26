# SpringAgentOps 产品需求文档 PRD

## 1. 文档信息

- **产品名称**：SpringAgentOps
- **文档版本**：v0.1
- **文档状态**：Draft
- **目标版本**：SpringAgentOps v0.1.0
- **开发方式**：Specification-Driven Development
- **产品形态**：开源、自托管、面向开发者的 AI Agent 工程平台
- **核心技术栈**：Spring Boot、Spring AI、React、TypeScript、MySQL 8.0+、OpenTelemetry
- **许可证建议**：Apache License 2.0

------

# 2. 产品概述

## 2.1 一句话介绍

SpringAgentOps 是一个面向 Spring AI 开发者、GitHub 开源项目维护者和企业 AI 团队的开源 Agent 可观测、评测与回归检查平台。

## 2.2 产品定位

SpringAgentOps 不负责创建新的 Agent 编排框架，也不提供通用聊天机器人能力。

它专注解决 AI Agent 开发完成之后的工程问题：

- Agent 实际执行了什么？
- 模型、工具和检索分别消耗了多少时间？
- 某次执行为什么失败？
- 修改 Prompt、模型或工具后，效果是否退化？
- 新版本是否增加了成本、延迟或安全风险？
- 如何在 GitHub Pull Request 合并前发现 AI 行为回归？

产品核心定位为：

> 观察 Agent、评测 Agent、比较 Agent、治理 Agent。

------

# 3. 背景与问题

## 3.1 行业背景

基于大语言模型的应用正在从简单对话逐渐发展为具备以下能力的 Agent 系统：

- 调用外部工具
- 检索企业知识
- 执行多步骤任务
- 调用数据库和第三方 API
- 根据上下文动态决策
- 与 GitHub、MCP Server 等系统交互

与传统确定性软件不同，Agent 的输出受模型、Prompt、上下文、检索结果和工具返回值共同影响。

即使代码没有明显错误，Agent 的行为也可能出现：

- 输出质量下降
- 工具选择错误
- 调用顺序异常
- Token 消耗增加
- 响应时间变长
- 敏感信息泄露
- Prompt 修改导致历史能力退化

传统日志、APM 和单元测试无法完整解决这些问题。

## 3.2 当前痛点

### P-001：执行过程不可见

开发者通常只能看到最终响应，无法快速还原 Agent 的模型调用、工具调用和检索过程。

### P-002：问题定位困难

一次 Agent 请求可能包含多个模型和工具调用。失败发生后，开发者难以确认具体失败节点。

### P-003：缺少稳定的回归测试

Prompt、模型、温度参数或知识库发生变化后，团队难以判断新版本是否优于旧版本。

### P-004：评测结果不统一

不同项目使用不同脚本和指标，评测无法复用，也难以形成团队质量标准。

### P-005：GitHub 工作流缺少 AI 质量门禁

传统 CI 可以检查代码测试，但不能检查 Agent 的任务成功率、成本和行为安全性。

### P-006：企业缺少治理能力

企业 AI 团队需要控制敏感数据采集、工具调用、成员权限和审计记录。

------

# 4. 产品目标

## 4.1 核心目标

### G-001：降低 Agent 问题定位成本

开发者可以通过 Trace 页面查看一次 Agent 请求的完整执行过程。

### G-002：建立可重复的 Agent 评测流程

用户可以通过数据集、评测器和 Baseline 对 Agent 版本进行比较。

### G-003：将 AI 回归检查集成到 GitHub

开源维护者可以在 Pull Request 中看到 Agent 行为是否退化。

### G-004：提供低门槛的 Spring AI 集成方式

Spring AI 应用通过引入 Starter 和少量配置即可完成接入。

### G-005：支持企业私有化部署

产品可以通过 Docker Compose 在用户自己的环境中部署。

### G-006：形成可扩展的开源生态

第三方开发者可以扩展评测器、数据存储和模型适配能力。

------

# 5. 非目标

v0.1.0 不计划实现以下能力：

- 不开发新的 Agent 编排框架
- 不开发拖拽式工作流编辑器
- 不提供通用 AI 聊天产品
- 不提供完整 Prompt IDE
- 不建设 MCP 工具市场
- 不实现完整 API Gateway
- 不实现 SaaS 计费系统
- 不实现 Kubernetes Operator
- 不提供自动代码修改功能
- 不提供完整企业 SSO
- 不支持多地域部署
- 不自研向量数据库
- 不在第一版拆分为微服务

这些能力可以作为后续版本的候选需求，但不得进入 v0.1.0 的开发范围。

------

# 6. 目标用户

## 6.1 Persona A：Spring AI 开发者

### 用户特征

- 使用 Java 和 Spring Boot
- 正在开发基于 Spring AI 的聊天、RAG 或 Agent 应用
- 需要调试模型和工具调用
- 对 OpenTelemetry 有一定了解，但不希望自行搭建完整平台

### 核心需求

- 快速接入
- 查看完整 Trace
- 查看模型和工具调用
- 统计 Token、费用和耗时
- 对比不同 Agent 版本

### 成功标准

开发者能够在不修改主要业务代码的情况下完成接入，并在控制台中看到第一条 Trace。

------

## 6.2 Persona B：GitHub 开源项目维护者

### 用户特征

- 维护 AI SDK、Agent、Prompt 或 RAG 相关项目
- 接收来自社区贡献者的 Pull Request
- 需要避免 Prompt 和模型配置变化导致功能退化
- 希望向贡献者展示清晰的质量报告

### 核心需求

- 安装 GitHub App
- 为仓库配置评测数据集
- 在 Pull Request 中自动运行评测
- 对比主分支与候选分支
- 根据质量门禁决定检查成功或失败

### 成功标准

维护者可以在 Pull Request 页面直接查看成功率、延迟、成本和失败案例的变化。

------

## 6.3 Persona C：企业 AI 团队

### 用户特征

- 同时维护多个 AI 项目
- 需要管理开发、测试和生产环境
- 关注成本、稳定性、安全性和权限
- 需要私有化部署

### 核心需求

- 项目隔离
- 环境管理
- API Key 管理
- 成员权限
- 数据脱敏
- 审计日志
- 评测质量门禁

### 成功标准

团队可以在统一平台中管理多个 Agent 项目，并追踪每个项目的质量和运行情况。

------

# 7. 核心使用场景

## UC-001：接入 Spring AI 应用

1. 开发者部署 SpringAgentOps。
2. 开发者在 Spring Boot 项目中添加 Starter。
3. 开发者配置服务器地址、项目 API Key 和环境名称。
4. 应用执行一次模型请求。
5. Starter 自动收集模型调用和工具调用信息。
6. Starter 异步批量上报 Trace。
7. 开发者在 React 控制台查看 Trace。

### 预期结果

用户不需要修改现有 ChatClient 或 Tool 的主要调用逻辑。

------

## UC-002：定位 Agent 工具调用失败

1. 用户在 Trace 列表中找到失败请求。
2. 用户打开 Trace 详情页面。
3. 页面显示完整 Span 执行树和时间瀑布图。
4. 用户选择失败的 Tool Span。
5. 页面显示工具名称、耗时、错误类型和脱敏后的错误信息。
6. 用户确认失败原因。

### 预期结果

用户能够定位失败发生在哪个步骤，而不是只能查看最终异常。

------

## UC-003：批量评测 Agent

1. 用户创建 Dataset。
2. 用户添加输入、期望输出和标签。
3. 用户创建 Evaluation Suite。
4. 用户选择目标 Agent Endpoint。
5. 系统异步执行所有 Test Case。
6. 系统运行评测器。
7. 系统聚合成功率、耗时、Token 和费用。
8. 用户查看 Evaluation Run 报告。

### 预期结果

同一个数据集可以重复执行，并用于比较不同版本。

------

## UC-004：比较两个 Agent 版本

1. 用户将一个 Evaluation Run 保存为 Baseline。
2. 用户修改 Prompt、模型或代码。
3. 用户再次执行 Evaluation。
4. 用户选择 Baseline 和 Candidate。
5. 系统生成差异报告。

### 报告至少包含

- 任务成功率变化
- 平均得分变化
- 平均费用变化
- P95 延迟变化
- Tool 错误数变化
- 新增失败案例
- 已修复案例
- 质量门禁结果

------

## UC-005：GitHub Pull Request 回归检查

1. 维护者安装 GitHub App。
2. 维护者绑定仓库、项目和 Evaluation Suite。
3. 项目收到 Pull Request 事件。
4. SpringAgentOps 创建候选版本评测任务。
5. 系统与主分支 Baseline 进行比较。
6. 系统创建或更新 GitHub Check Run。
7. 检查结果显示关键指标和回归案例。

### 预期结果

质量退化超过阈值时，GitHub Check 状态为失败。

------

# 8. MVP 产品范围

v0.1.0 采用 Trace-first 策略，按四个能力阶段交付。

## 8.1 M1：Agent Trace 接入与可视化

- Spring Boot Starter
- Java SDK
- Trace 批量上报接口
- ChatModel 调用采集
- Tool Calling 采集
- Token、耗时和异常采集
- 内容采集开关
- 数据脱敏
- Trace 查询
- Trace 执行树
- Trace 时间瀑布图

## 8.2 M2：数据集与评测

- Dataset 管理
- Test Case 管理
- JSONL 导入导出
- Evaluation Suite
- Evaluation Run
- 确定性评测器
- 评测结果报告
- Baseline 保存

## 8.3 M3：版本比较与质量门禁

- Baseline 与 Candidate 比较
- 指标差异计算
- 回归案例识别
- Quality Gate 配置
- 评测成功或失败结论

## 8.4 M4：GitHub 集成

- GitHub App 安装
- Repository 绑定
- Webhook 接收
- Pull Request 触发
- GitHub Check Run
- 回归摘要
- 失败原因展示

------

# 9. 功能需求

## 9.1 项目与环境管理

### FR-PROJECT-001

系统必须支持创建、查看、修改和归档 Project。

### FR-PROJECT-002

每个 Project 必须拥有唯一标识。

### FR-PROJECT-003

每个 Project 必须支持多个 Environment。

默认环境包括：

- development
- testing
- staging
- production

### FR-PROJECT-004

不同 Project 的数据必须逻辑隔离。

### FR-PROJECT-005

用户必须能够为 Project 创建和吊销 API Key。

### FR-PROJECT-006

API Key 创建后只允许完整显示一次。

### FR-PROJECT-007

数据库中不得保存可直接使用的 API Key 明文。

------

## 9.2 Spring Boot Starter

### FR-SDK-001

系统必须提供独立的 Spring Boot Starter。

### FR-SDK-002

Starter 必须支持通过配置文件启用和关闭。

### FR-SDK-003

Starter 必须支持配置：

- 服务端地址
- Project API Key
- Environment
- Service Name
- 批次大小
- 上报间隔
- 队列容量
- 内容采集开关
- 脱敏规则

### FR-SDK-004

Starter 必须采集 Spring AI ChatModel Observation。

### FR-SDK-005

Starter 必须采集 Tool Calling 的开始时间、结束时间、状态和异常。

### FR-SDK-006

Starter 必须支持 Trace ID 传播。

### FR-SDK-007

Starter 上报失败不得中断宿主应用的业务请求。

### FR-SDK-008

Starter 必须使用有界队列，防止遥测数据无限占用内存。

### FR-SDK-009

队列满时必须按照配置丢弃旧数据或新数据，并记录内部指标。

### FR-SDK-010

Starter 不得在日志中输出 Project API Key。

------

## 9.3 Trace 数据采集

### FR-TRACE-001

系统必须支持批量接收 Trace。

### FR-TRACE-002

每个 Trace 必须包含：

- Trace ID
- Project
- Environment
- Service Name
- 开始时间
- 结束时间
- 状态
- Span 列表

### FR-TRACE-003

每个 Span 必须包含：

- Span ID
- Parent Span ID
- Span Type
- Span Name
- 开始时间
- 结束时间
- 状态
- Attributes

### FR-TRACE-004

Span Type 至少支持：

- AGENT
- MODEL
- TOOL
- RETRIEVAL
- EVALUATOR
- CUSTOM

### FR-TRACE-005

系统必须支持同一 Trace 跨多个服务上报 Span。

### FR-TRACE-006

系统必须根据 Trace ID 和 Span ID 幂等处理重复数据。

### FR-TRACE-007

批量接口必须支持部分成功响应。

### FR-TRACE-008

批量接口必须限制单个请求中的 Trace 数量和请求体大小。

### FR-TRACE-009

批量接口必须支持 GZIP 请求。

### FR-TRACE-010

系统必须保存事件 Schema Version。

------

## 9.4 Trace 查询与可视化

### FR-CONSOLE-001

用户必须能够按照时间范围查询 Trace。

### FR-CONSOLE-002

用户必须能够按照以下条件筛选：

- 状态
- Environment
- Service Name
- Agent
- 模型
- Tool
- 最低耗时
- Trace ID

### FR-CONSOLE-003

Trace 列表必须展示：

- 开始时间
- Service Name
- Agent
- 状态
- 总耗时
- 输入 Token
- 输出 Token
- 估算费用

### FR-CONSOLE-004

Trace 详情页面必须展示 Span 执行树。

### FR-CONSOLE-005

Trace 详情页面必须展示 Span 时间瀑布图。

### FR-CONSOLE-006

用户选择 Span 后，页面必须展示：

- Span 类型
- Span 名称
- 模型或工具名称
- 开始时间
- 持续时间
- 状态
- Attributes
- 输入
- 输出
- 错误

### FR-CONSOLE-007

未启用内容采集时，界面必须明确显示内容未采集，而不是显示空字符串。

### FR-CONSOLE-008

大尺寸输入输出必须按需加载，不能随 Trace 列表接口返回。

------

## 9.5 敏感信息与脱敏

### FR-SECURITY-001

模型输入、模型输出、工具参数和工具结果必须默认不采集。

### FR-SECURITY-002

用户必须显式开启内容采集。

### FR-SECURITY-003

所有启用采集的内容必须在持久化前经过脱敏处理。

### FR-SECURITY-004

系统必须支持以下脱敏方式：

- JSON Path
- Header 名称
- Query 参数名称
- 正则表达式
- 固定字段名称

### FR-SECURITY-005

系统必须提供默认敏感字段规则，包括：

- password
- token
- authorization
- apiKey
- secret
- cookie
- accessToken
- refreshToken

### FR-SECURITY-006

脱敏后的内容不得支持恢复。

### FR-SECURITY-007

系统必须记录脱敏规则变更审计日志。

------

## 9.6 Dataset 管理

### FR-DATASET-001

用户必须能够创建、查看、修改、复制和归档 Dataset。

### FR-DATASET-002

每个 Dataset 必须属于一个 Project。

### FR-DATASET-003

Dataset 必须支持版本号。

### FR-DATASET-004

Test Case 至少包含：

- 名称
- 输入
- 期望输出
- Metadata
- Tags
- 是否启用

### FR-DATASET-005

系统必须支持通过 JSONL 导入 Test Case。

### FR-DATASET-006

系统必须支持将 Dataset 导出为 JSONL。

### FR-DATASET-007

导入失败时，系统必须返回具体行号和错误原因。

### FR-DATASET-008

已被 Evaluation Run 使用的 Dataset Version 不得被原地修改。

------

## 9.7 Evaluation Suite

### FR-EVAL-001

用户必须能够创建 Evaluation Suite。

### FR-EVAL-002

Evaluation Suite 必须关联：

- Dataset Version
- Agent Endpoint
- Evaluator 列表
- 执行参数
- 并发限制
- 超时时间

### FR-EVAL-003

v0.1.0 必须提供以下内置 Evaluator：

- Exact Match
- Contains
- Regex Match
- JSON Schema
- Tool Called
- Tool Sequence
- Maximum Latency
- Maximum Token Usage
- Maximum Estimated Cost

### FR-EVAL-004

每个 Evaluator 必须返回：

- Pass
- Fail
- Error
- Score
- Reason
- Details

### FR-EVAL-005

LLM-as-a-Judge 可以作为可选扩展，但不得成为系统默认评测方式。

### FR-EVAL-006

用户必须能够单独启用或禁用某个 Evaluator。

------

## 9.8 Evaluation Run

### FR-RUN-001

用户必须能够手动创建 Evaluation Run。

### FR-RUN-002

Evaluation Run 必须异步执行。

### FR-RUN-003

Evaluation Run 状态至少包括：

- PENDING
- RUNNING
- COMPLETED
- FAILED
- CANCELLED

### FR-RUN-004

用户必须能够查看运行进度。

### FR-RUN-005

系统必须记录每个 Test Case 的：

- Agent 输出
- Trace ID
- 评测器结果
- Token
- 耗时
- 费用
- 错误

### FR-RUN-006

单个 Test Case 失败不得直接终止整个 Evaluation Run。

### FR-RUN-007

用户必须能够取消尚未结束的 Evaluation Run。

### FR-RUN-008

Evaluation Run 完成后必须生成聚合指标。

------

## 9.9 Baseline 比较

### FR-COMPARE-001

用户必须能够将已完成的 Evaluation Run 标记为 Baseline。

### FR-COMPARE-002

系统必须支持比较 Baseline 与 Candidate。

### FR-COMPARE-003

比较结果至少包含：

- 总成功率变化
- 平均评分变化
- 平均费用变化
- 平均延迟变化
- P95 延迟变化
- Tool 错误变化
- 新增失败案例
- 已修复案例

### FR-COMPARE-004

比较必须基于相同 Dataset Version。

### FR-COMPARE-005

Dataset Version 不一致时，系统必须拒绝直接比较并说明原因。

------

## 9.10 Quality Gate

### FR-GATE-001

用户必须能够为 Project 配置 Quality Gate。

### FR-GATE-002

Quality Gate 至少支持以下规则：

- 成功率不得下降超过指定比例
- 平均评分不得低于指定值
- 平均费用不得增加超过指定比例
- P95 延迟不得增加超过指定比例
- 安全评测不得出现失败
- 指定核心案例必须通过

### FR-GATE-003

Quality Gate 必须返回：

- PASSED
- FAILED
- NOT_EVALUATED

### FR-GATE-004

失败结果必须包含具体失败规则和实际指标。

------

## 9.11 GitHub App

### FR-GITHUB-001

系统必须支持用户安装 GitHub App。

### FR-GITHUB-002

用户必须能够将 GitHub Repository 绑定到 SpringAgentOps Project。

### FR-GITHUB-003

系统必须验证 GitHub Webhook 签名。

### FR-GITHUB-004

系统必须记录 GitHub Delivery ID，并防止重复处理。

### FR-GITHUB-005

系统必须支持处理 Pull Request 相关事件。

### FR-GITHUB-006

用户必须能够配置触发评测的分支和文件路径。

### FR-GITHUB-007

系统必须能够为 Pull Request 创建 GitHub Check Run。

### FR-GITHUB-008

GitHub Check Run 必须展示：

- Baseline
- Candidate
- 成功率变化
- 费用变化
- 延迟变化
- Quality Gate 结果
- 主要失败案例
- SpringAgentOps 报告链接

### FR-GITHUB-009

Quality Gate 失败时，Check Run 必须返回失败状态。

### FR-GITHUB-010

评测执行异常时，Check Run 必须返回中立或失败状态，并说明执行错误，不能错误地标记为质量回归。

------

## 9.12 审计日志

### FR-AUDIT-001

系统必须记录以下操作：

- Project 创建和归档
- API Key 创建和吊销
- 内容采集开关修改
- 脱敏规则修改
- Dataset 修改
- Baseline 修改
- Quality Gate 修改
- GitHub Repository 绑定和解绑

### FR-AUDIT-002

审计记录必须包含：

- 操作类型
- 操作者
- 时间
- 目标资源
- 修改前摘要
- 修改后摘要

### FR-AUDIT-003

普通用户不得修改或删除审计日志。

------

# 10. 信息架构

```text
/
├── login
├── projects
│   └── /:projectId
│       ├── overview
│       ├── traces
│       │   └── /:traceId
│       ├── datasets
│       │   └── /:datasetId
│       ├── evaluation-suites
│       │   └── /:suiteId
│       ├── evaluation-runs
│       │   └── /:runId
│       ├── comparisons
│       ├── quality-gates
│       ├── integrations
│       │   └── github
│       ├── api-keys
│       ├── audit-logs
│       └── settings
└── administration
```

------

# 11. 核心页面需求

## 11.1 项目概览

必须展示：

- 最近 24 小时 Trace 数量
- 成功率
- 平均耗时
- Token 使用量
- 估算费用
- 最近 Evaluation Run
- 当前 Baseline
- GitHub 集成状态

## 11.2 Trace 列表

必须支持：

- 分页
- 排序
- 组合筛选
- Trace ID 精确查询
- 时间范围快速选择
- 保存查询参数到 URL

## 11.3 Trace 详情

页面建议分为三部分：

- 左侧：Span 执行树
- 中间：时间瀑布图
- 右侧：Span 属性和内容

用户点击树节点或瀑布图节点时，两个区域必须同步选中。

## 11.4 Evaluation Run 报告

必须展示：

- 运行状态
- 完成进度
- 总成功率
- 平均得分
- 平均耗时
- P95 延迟
- 平均 Token
- 平均费用
- Test Case 结果列表
- 失败原因
- Trace 链接

## 11.5 Comparison 页面

必须突出展示指标变化，而不是只展示两个独立报告。

变化状态建议包括：

- Improved
- Regressed
- Unchanged
- Not Comparable

------

# 12. 用户权限

v0.1.0 提供基础 Project 级角色。

## OWNER

- 管理 Project
- 管理成员
- 管理 API Key
- 管理 GitHub 集成
- 管理安全策略
- 删除或归档资源

## MAINTAINER

- 管理 Dataset
- 管理 Evaluation
- 管理 Baseline
- 管理 Quality Gate
- 查看 Trace
- 管理 GitHub 评测配置

## DEVELOPER

- 查看 Trace
- 创建 Evaluation Run
- 查看 Dataset
- 查看 Comparison

## VIEWER

- 只读查看 Trace、Evaluation 和报表

权限不足时，后端必须返回明确的拒绝结果，不能仅依赖前端隐藏按钮。

------

# 13. 非功能需求

## 13.1 性能

### NFR-PERF-001

Starter 的同步采集过程不得执行网络请求。

### NFR-PERF-002

Starter 必须通过异步队列完成上报。

### NFR-PERF-003

在不包含大型内容字段时，Trace 列表接口的 P95 响应时间目标为 500 毫秒以内。

### NFR-PERF-004

Trace 详情接口的 P95 响应时间目标为 1 秒以内。

### NFR-PERF-005

Evaluation Runner 必须支持配置最大并发量。

## 13.2 可靠性

### NFR-REL-001

Ingestion API 必须支持幂等处理。

### NFR-REL-002

异步任务必须通过持久化状态恢复。

### NFR-REL-003

服务重启后，未完成的 Evaluation Run 必须能够继续或明确标记失败。

### NFR-REL-004

GitHub Webhook 重复投递不得创建重复 Evaluation Run。

## 13.3 安全性

### NFR-SEC-001

所有生产接口必须进行身份认证。

### NFR-SEC-002

Project API Key 必须经过安全哈希后保存。

### NFR-SEC-003

GitHub Webhook 必须进行签名验证。

### NFR-SEC-004

所有敏感配置不得写入普通日志。

### NFR-SEC-005

前端不得在浏览器本地存储长期有效的 Project API Key。

### NFR-SEC-006

系统必须防止用户跨 Project 访问数据。

## 13.4 可部署性

### NFR-DEPLOY-001

项目必须提供 Docker Compose。

### NFR-DEPLOY-002

默认部署不得强制依赖商业云服务。

### NFR-DEPLOY-003

用户必须能够使用 MySQL 8.0+ 和本地文件存储启动 MVP。

### NFR-DEPLOY-004

项目必须提供健康检查和就绪检查接口。

## 13.5 可维护性

### NFR-MAINTAIN-001

后端采用模块化单体。

### NFR-MAINTAIN-002

模块之间不得直接访问其他模块的 Repository。

### NFR-MAINTAIN-003

外部 REST API 必须维护 OpenAPI 契约。

### NFR-MAINTAIN-004

数据库变更必须通过 Flyway 管理。

### NFR-MAINTAIN-005

关键架构决策必须记录为 ADR。

## 13.6 可测试性

### NFR-TEST-001

每项功能需求必须关联至少一个自动化测试或明确的人工验收场景。

### NFR-TEST-002

后端集成测试必须使用 Testcontainers。

### NFR-TEST-003

核心用户流程必须具备 Playwright 端到端测试。

### NFR-TEST-004

Starter 必须具备兼容性测试和失败隔离测试。

------

# 14. 数据保留策略

v0.1.0 提供 Project 级基础数据保留配置。

默认建议：

- Trace 元数据：30 天
- Trace 内容：7 天
- Evaluation Run：长期保存
- Audit Log：长期保存
- GitHub Delivery 记录：30 天

### FR-RETENTION-001

系统必须支持定时删除超过保留周期的 Trace。

### FR-RETENTION-002

删除 Trace 时，关联的大型输入输出对象必须同步删除。

### FR-RETENTION-003

Evaluation Run 引用的 Trace 在删除后，评测结果摘要必须仍可查看。

------

# 15. 产品指标

## 15.1 激活指标

### M-ACT-001

用户成功部署 SpringAgentOps。

### M-ACT-002

用户成功创建第一个 Project。

### M-ACT-003

用户成功接入第一个 Spring AI 应用。

### M-ACT-004

用户在控制台看到第一条完整 Trace。

核心激活事件定义为：

> 用户在创建 Project 后成功查看第一条包含 MODEL Span 的 Trace。

## 15.2 使用指标

- 每周活跃 Project 数
- 每周接入应用数
- 每周 Trace 数
- 每周 Evaluation Run 数
- 每周 GitHub Check Run 数
- Baseline 使用率
- Quality Gate 使用率

## 15.3 开源生态指标

- GitHub Star 数
- Fork 数
- 外部 Contributor 数
- Good First Issue 完成数
- Issue 首次响应时间
- Pull Request 合并时间
- 文档访问到成功接入的转化率

## 15.4 质量指标

- Ingestion 成功率
- Trace 数据丢弃率
- Evaluation Run 成功率
- GitHub Webhook 处理成功率
- API P95 响应时间
- Starter 对宿主应用增加的延迟
- 前端错误率

------

# 16. 发布里程碑

## Milestone 0：项目基线

交付内容：

- 项目 Constitution
- PRD
- 架构设计
- 领域模型
- 威胁模型
- ADR
- CI
- Docker Compose
- Contributor Guide
- Code of Conduct

## Milestone 1：Trace Vertical Slice

交付链路：

```text
Spring AI Demo
→ Spring Boot Starter
→ Ingestion API
→ MySQL 8.0+
→ Trace Query API
→ React Trace Console
```

发布候选版本：

```text
v0.0.1
```

## Milestone 2：Evaluation Vertical Slice

交付链路：

```text
Dataset
→ Evaluation Suite
→ Agent Runner
→ Evaluator
→ Evaluation Report
```

发布候选版本：

```text
v0.0.2
```

## Milestone 3：Baseline 与 Quality Gate

交付内容：

- Baseline
- Candidate Comparison
- Regression Cases
- Quality Gate

发布候选版本：

```text
v0.0.3
```

## Milestone 4：GitHub Regression

交付链路：

```text
Pull Request
→ GitHub Webhook
→ Evaluation Run
→ Baseline Comparison
→ GitHub Check Run
```

发布版本：

```text
v0.1.0
```

------

# 17. v0.1.0 发布验收标准

满足以下全部条件后才能发布：

1. 用户可以通过 Docker Compose 完成部署。
2. 用户可以创建 Project 和 API Key。
3. Spring AI 示例应用可以通过 Starter 接入。
4. 用户可以看到 MODEL 和 TOOL Span。
5. Trace 详情可以展示执行树和时间瀑布图。
6. 内容采集默认关闭。
7. 脱敏规则在数据持久化前执行。
8. 用户可以创建 Dataset。
9. 用户可以运行批量 Evaluation。
10. 系统提供至少五种确定性 Evaluator。
11. 用户可以保存 Baseline。
12. 用户可以比较 Baseline 与 Candidate。
13. 用户可以配置至少三类 Quality Gate。
14. GitHub App 可以响应 Pull Request。
15. GitHub Check Run 可以展示回归报告。
16. 核心 API 具备 OpenAPI 文档。
17. 核心需求具备自动化测试。
18. Quick Start 在全新环境中验证通过。
19. 仓库准备至少五个 Good First Issue。
20. 项目不存在阻塞发布的高危安全问题。

------

# 18. 风险与应对

## R-001：项目范围过大

### 风险

Trace、Evaluation、GitHub 和治理能力同时开发，可能导致迟迟无法发布。

### 应对

严格采用纵向切片开发，第一阶段只实现 Trace 完整闭环。

------

## R-002：Trace 数据量增长过快

### 风险

普通 MySQL Trace/Span 表可能在高数据量下出现表/索引规模、查询和保留清理压力。

### 应对

- MVP 使用普通 InnoDB 表、Project/时间复合索引和有界查询
- 提供可恢复的有界批次数据保留策略
- 大字段存储到对象存储
- 监控表/索引规模、查询延迟和清理 backlog；持续超出 SLO 时基于基准测试与新 ADR 评估分区、归档或 ClickHouse
- 预留 TraceStore 接口
- 后续支持 ClickHouse

------

## R-003：评测结果可信度不足

### 风险

LLM-as-a-Judge 可能存在波动和偏差。

### 应对

- 默认提供确定性 Evaluator
- LLM 评测仅作为插件
- 保存评测器版本和参数
- 支持多次运行
- 对结果标注评测方法

------

## R-004：敏感数据泄露

### 风险

Prompt、工具参数和模型输出可能包含用户隐私或密钥。

### 应对

- 默认不采集内容
- 持久化前脱敏
- 项目级权限
- 审计日志
- 数据保留策略
- 文档中明确安全配置

------

## R-005：GitHub 评测成本过高

### 风险

每个 Pull Request 都运行完整数据集可能产生较高模型费用。

### 应对

- 支持按路径触发
- 支持轻量 Evaluation Suite
- 支持最大测试数量
- 支持费用上限
- 支持手动重新运行
- 后续支持抽样评测

------

## R-006：Spring AI 版本兼容问题

### 风险

Spring AI API 快速演进可能导致 Starter 维护成本增加。

### 应对

- 将 Spring AI 适配与核心 SDK 分离
- 明确支持版本范围
- 建立兼容性测试矩阵
- 避免业务模型直接依赖 Spring AI 内部类型

------

# 19. SDD 执行要求

本 PRD 是平台级产品规格。

每个具体功能必须创建独立 Feature Specification，例如：

```text
specs/
├── 001-trace-event-contract/
├── 002-spring-boot-starter/
├── 003-trace-ingestion/
├── 004-trace-console/
├── 005-dataset-management/
├── 006-evaluation-runner/
├── 007-baseline-comparison/
├── 008-quality-gate/
└── 009-github-regression/
```

每个 Feature 必须包含：

- `spec.md`
- `clarification.md`
- `plan.md`
- `tasks.md`
- `traceability.md`
- `contracts/`
- `checklists/`

开发顺序必须为：

```text
需求规格
→ 澄清
→ 技术计划
→ API 与事件契约
→ 测试设计
→ 任务拆分
→ 实现
→ 规格一致性检查
```

没有通过规格评审的 Feature 不得进入编码阶段。

------

# 20. 推荐首个 Feature

首个功能建议定义为：

```text
001-trace-event-contract
```

目标是先统一 SpringAgentOps 的 Trace 数据模型和上报契约。

该 Feature 应完成：

- Trace 和 Span 字段定义
- Span Type 定义
- Schema Version 规则
- OpenTelemetry 字段映射
- SpringAgentOps 扩展字段
- JSON Schema
- 批量上报 OpenAPI
- 幂等规则
- 大小限制
- 部分成功响应
- 敏感内容处理规则

在 Trace Event Contract 被批准之前，不应开发 Starter、Ingestion Controller 或 Trace Console。
