# ADR-0002：Trace 事件模型优先兼容 OpenTelemetry

- 状态：Accepted
- 日期：2026-07-21
- 决策者：项目维护者

## 背景

Agent 遥测涉及模型、工具、检索、MCP 与自定义步骤。如果定义完全私有的事件模型，客户端适配、生态互操作和长期演进成本会显著增加。

## 决策

SpringAgentOps Trace/Span 使用 OpenTelemetry Trace 标识、时间、状态、Resource 与 GenAI 语义约定作为标准基础，并通过带命名空间、版本化的扩展字段表达平台特有信息。

第一项 Feature `001-trace-event-contract` 必须维护标准字段映射、扩展字段表、Schema Version 和未知字段处理规则。该决策不等于 v0.1.0 必须直接暴露原生 OTLP 端点。

## 理由

- 降低 Spring AI 和其他 Agent SDK 的接入成本。
- 保留与现有采集器、后端和生态工具互操作的可能。
- 避免重新发明 Trace 层级、资源与 Span 语义。

## 后果

正面：协议更开放，SDK 与存储模型可围绕稳定概念设计。

负面：上游语义约定会演进；需要兼容矩阵、映射测试和扩展命名治理，不能机械暴露任意 Attribute。

## 备选方案

- 完全私有 Schema：短期自由，但锁定生态并提高迁移成本。
- 仅保存原始 OTLP：无法直接表达产品查询、评测关联和治理状态。

## 合规验证

- JSON Schema 与 OpenAPI 中的字段可追踪到映射表。
- 扩展字段有命名空间、版本和数据上限。
- 标准/扩展往返转换具备契约测试。
