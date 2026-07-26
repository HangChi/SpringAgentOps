# 架构与数据流

SpringAgentOps 是 Spring Boot 模块化单体、React Trace Console 和 Java Starter 的组合。Starter 把
Spring AI Observation 转换成 OpenTelemetry 对齐的 Trace Batch，经有界队列异步写入 Ingestion API；
后端先认证、限流和脱敏，再以事务写入 MySQL。大内容通过 `ContentStore` 保存，查询 API 只返回 Project
授权范围内的数据。

```mermaid
flowchart LR
  Agent["Spring AI Agent"] --> Starter["SpringAgentOps Starter"]
  Starter --> Queue["Bounded queue"]
  Queue --> Ingestion["Ingestion API"]
  Ingestion --> Redaction["Policy and redaction"]
  Redaction --> MySQL["MySQL metadata"]
  Redaction --> Content["ContentStore"]
  MySQL --> Query["Trace Query API"]
  Query --> Console["Trace Console"]
  Dataset["Dataset versions"] --> Evaluation["Evaluation runner"]
  Evaluation --> Baseline["Baseline comparison"]
  Baseline --> Gate["Quality gate"]
  GitHub["GitHub App"] --> Gate
```

文字替代：Agent 经 Starter 和有界队列发送到 Ingestion；脱敏后元数据进 MySQL、大内容进 ContentStore；
Query 为 Console 提供 Project 隔离读取；Dataset 驱动 Evaluation，再进入 Baseline、Gate 和 GitHub
PR 回归链。

后端按 feature package 分组，跨模块只能调用公开应用服务、稳定接口或领域事件，不能访问其他模块的
Repository。详细约束以[平台架构](../../specs/000-platform/architecture.md)和
[项目宪法](../../.specify/memory/constitution.md)为准。
