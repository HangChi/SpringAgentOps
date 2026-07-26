# 平台未决问题

- 状态：Open
- 更新日期：2026-07-22

本文只收集会影响实现或外部承诺的问题。结论应进入 ADR、Feature `clarification.md` 或相应契约，随后关闭本条目。

| ID | 问题 | 当前建议 | 决策截止点 |
| --- | --- | --- | --- |
| OQ-003 | 浏览器用户的登录、身份提供方和首次管理员引导未定义。 | 单独建立 Identity/Bootstrap Feature；在此前不承诺具体 IdP。 | Console 实现前 |
| OQ-004 | Organization 是否为 MVP 用户可见概念，还是仅作为内部默认租户。 | MVP UI 以 Project 为中心，Organization 先保留领域边界。 | Project Feature 前 |
| OQ-009 | Evaluation Worker 的领取、租约、重试和重启恢复语义未定义。 | 使用数据库持久化状态与有界重试，具体状态机写 ADR。 | Evaluation Runner 前 |
| OQ-011 | Baseline 的唯一范围（Project、Suite、Agent/分支）未定义。 | 建议以 Project + Suite + 命名 Channel 为范围。 | Baseline Feature 前 |
| OQ-012 | GitHub App 的最小权限、回调 URL、凭据轮换与 Check 状态映射未固化。 | 在 GitHub Feature 中形成权限清单和威胁复核。 | GitHub App 注册前 |

## 关闭规则

关闭问题时记录：结论、批准人/评审记录、决策日期、落地文档链接，以及受影响需求/契约。仅从列表删除不视为完成。

## 已形成 Feature 结论

以下问题已从平台开放列表移入 `001-trace-event-contract` 的[澄清记录](../specs/001-trace-event-contract/clarification.md)，将在该 Feature 获批时正式关闭：

| ID | 结论摘要 | 记录位置 |
| --- | --- | --- |
| OQ-001 | 首个 Feature 使用 `001-trace-event-contract`；Ingestion 实现后置 | Q-001 |
| OQ-002 | 线协议内联 Content；服务端默认本地文件 ContentStore，可选 S3-compatible | Q-013 |
| OQ-005 | 显式 IN_PROGRESS/COMPLETE；迟到 Span 可合并；超时为服务端策略 | Q-007 |
| OQ-006 | Project 级 request key + Span 业务键；202/207/409 语义固定 | Q-009–Q-011 |
| OQ-007 | v1.0.0 不提供原生 OTLP；提供 OTel 映射 | Q-002、Q-014 |
| OQ-008 | CALCULATED 必须含金额/币种/priceVersion；未知用 UNAVAILABLE | Q-017 |
| OQ-010 | Dataset JSONL 全量预检，存在任何错误时零提交；有效文件在单事务中创建一个 Draft Version | [007 clarification](../specs/007-dataset-management/clarification.md) 与 [JSONL contract](../specs/007-dataset-management/contracts/jsonl.md) |

## 已关闭问题

| ID | 结论 | 日期 |
| --- | --- | --- |
| OQ-013 | 采用 [Apache License 2.0](../LICENSE)，发布坐标记录在 015 澄清与发布文档。 | 2026-07-26 |
| OQ-014 | 使用 GitHub Private Vulnerability Reporting 接收漏洞；一般支持、行为准则与治理渠道已互链。 | 2026-07-26 |
