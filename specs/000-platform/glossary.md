# SpringAgentOps 术语表

- 状态：Draft

| 术语 | 定义 |
|---|---|
| Agent | 使用模型、Prompt、上下文和工具完成任务的被观察/评测应用。SpringAgentOps 本身不负责编排 Agent。 |
| Project | 数据隔离、权限、安全策略、API Key 与保留策略的主要业务边界。 |
| Environment | Project 内的运行环境，如 development、testing、staging、production。 |
| Trace | 一次端到端 Agent 执行，由一个或多个 Span 构成，可跨服务。 |
| Span | Trace 中可计时、带状态的执行步骤，例如模型、工具或检索调用。 |
| MODEL Span | 一次模型调用，通常记录模型标识、耗时、Token、状态和可选脱敏内容。 |
| TOOL Span | 一次工具调用，记录工具名称、时间、状态、错误和可选脱敏内容。 |
| RETRIEVAL Span | 一次检索操作，包括向量、搜索或知识源调用。 |
| Schema Version | 遥测或契约结构版本，用于兼容判断和演进。 |
| Content | 模型输入/输出或工具参数/结果等潜在敏感大字段；默认不采集。 |
| Redaction | 在持久化或转发前不可逆替换敏感字段的处理。 |
| Dataset | 用于评测的逻辑测试数据集合。 |
| Dataset Version | Dataset 的不可变快照，是 Evaluation 可重复和可比较的边界。 |
| Test Case | Dataset Version 中的一条输入、期望、标签和元数据。 |
| Evaluation Suite | Dataset Version、目标 Agent、Evaluator 和执行参数的配置集合。 |
| Evaluator | 对一个 Test Case 的 Agent 输出执行规则并返回 PASS/FAIL/ERROR、分数和解释的组件。 |
| Deterministic Evaluator | 相同输入和参数产生可重复结论的评测器，如 Exact Match、Regex、JSON Schema。 |
| LLM-as-a-Judge | 使用语言模型判断输出质量的可选评测器；不是默认或唯一质量依据。 |
| Evaluation Run | Evaluation Suite 的一次异步执行，包含各 Case 结果和聚合指标。 |
| Baseline | 被标记为比较基准的已完成 Evaluation Run。 |
| Candidate | 与 Baseline 比较的候选 Evaluation Run。 |
| Comparison | 在相同 Dataset Version 上计算 Baseline 与 Candidate 指标和案例变化。 |
| Quality Gate | 将比较指标映射为 PASSED、FAILED 或 NOT_EVALUATED 的版本化规则集合。 |
| Regression | Candidate 相对 Baseline 发生超出规则阈值的质量、成本、延迟或安全退化。 |
| GitHub Check Run | GitHub Pull Request 上展示评测执行和 Quality Gate 结论的检查结果。 |
| Ingestion | 认证、校验、脱敏、去重并接收遥测批次的过程。 |
| Idempotency | 同一有效请求重复处理不会创建重复业务结果的性质。 |
| Partial Success | 批次中有效项被接受、无效项逐项返回错误的响应语义。 |
| Transactional Outbox | 业务状态与待发布事件在同一数据库事务中落库，由 Worker 可靠投递的模式。 |
| OpenTelemetry | 项目优先兼容的开放遥测标准和语义约定。 |
| SDD | Specification-Driven Development；先完成规格、澄清、计划、契约和任务，再实现。 |
| ADR | Architecture Decision Record；记录关键架构选择、理由、后果与替代方案。 |
