# SpringAgentOps 平台愿景

- 状态：Draft
- 目标版本：v0.1.0
- 来源：[`prd.md`](prd.md)、[`spec.md`](spec.md)

## 愿景

让 Spring AI 团队能够用开放、自托管、可重复的工程方法观察 Agent、评测 Agent、比较 Agent，并在交付前治理 Agent 的质量、成本、延迟与安全风险。

## 问题陈述

Agent 行为同时受到模型、Prompt、上下文、检索结果和工具返回值影响。传统日志和单元测试通常只能解释代码是否执行，无法完整回答执行链路、失败节点、质量退化或成本变化。

SpringAgentOps 通过 Trace 数据闭环和可重复评测，将这些非确定性行为转化为可查询、可比较、可进入 CI 的工程证据。

## 目标用户与预期结果

| 用户 | 核心任务 | 成功结果 |
|---|---|---|
| Spring AI 开发者 | 低改动接入、查看模型和工具调用、定位失败 | 创建 Project 后看到第一条包含 MODEL Span 的完整 Trace |
| GitHub 开源维护者 | 对 PR 运行评测并解释回归 | 在 Check Run 中直接看到质量、成本、延迟和失败案例变化 |
| 企业 AI 团队 | 管理多个项目、环境、安全策略和审计 | 在自托管平台中隔离项目并追踪质量与运行情况 |

## v0.1.0 目标

1. 打通 Spring AI 应用到 Trace Console 的完整纵向链路。
2. 建立 Dataset、Evaluation Suite、Evaluation Run 和确定性 Evaluator 的可重复评测闭环。
3. 支持相同 Dataset Version 上的 Baseline/Candidate 比较和 Quality Gate。
4. 通过 GitHub App 将回归结论发布到 Pull Request。
5. 默认保护敏感内容，并支持项目隔离、基础角色和关键操作审计。
6. 使用 Docker Compose 提供不依赖商业云服务的本地部署路径。

## 非目标

v0.1.0 不包含 Agent 编排器、拖拽式流程、通用聊天产品、完整 Prompt IDE、MCP 市场、完整 API Gateway、SaaS 计费、Kubernetes Operator、自动代码修改、完整企业 SSO、多地域部署、自研向量数据库或微服务拆分。

## 产品原则

- Trace-first：先完成可观测数据闭环，再扩展评测和 GitHub 集成。
- Evidence over intuition：质量结论应由可追踪数据和可解释规则支持。
- Secure by default：内容默认不采集，采集前脱敏。
- Local first：开发和演示不依赖付费云模型。
- Standards first：兼容 OpenTelemetry 和公开契约。

## 成功指标

核心激活事件：用户创建 Project 后，成功查看第一条包含 MODEL Span 的 Trace。

产品进一步追踪每周活跃 Project、接入应用、Trace、Evaluation Run、GitHub Check Run、Baseline/Quality Gate 使用率，以及 Ingestion、Evaluation、Webhook 成功率和 API 性能。

## 交付顺序

```text
Milestone 0 项目基线
  → Milestone 1 Trace Vertical Slice (v0.0.1)
  → Milestone 2 Evaluation Vertical Slice (v0.0.2)
  → Milestone 3 Baseline 与 Quality Gate (v0.0.3)
  → Milestone 4 GitHub Regression (v0.1.0)
```
