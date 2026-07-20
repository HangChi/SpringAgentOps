# 平台未决问题

- 状态：Open
- 更新日期：2026-07-20

本文只收集会影响实现或外部承诺的问题。结论应进入 ADR、Feature `clarification.md` 或相应契约，随后关闭本条目。

| ID | 问题 | 当前建议 | 决策截止点 |
|---|---|---|---|
| OQ-001 | 平台 [`spec.md`](../specs/000-platform/spec.md) 示例中的首个 Feature 为 `001-trace-ingestion`，而 [`prd.md`](../specs/000-platform/prd.md) 最终推荐为 `001-trace-event-contract`。 | 采用 PRD 的 `001-trace-event-contract`，将 Ingestion 实现作为后续 Feature。 | 创建首个 Feature 前 |
| OQ-002 | MVP 大字段存储既描述为 S3 兼容对象存储，也要求 PostgreSQL + 本地文件即可启动。 | 定义 `ContentStore`，默认本地文件，可选 S3 兼容适配器。 | Trace 内容契约/部署计划前 |
| OQ-003 | 浏览器用户的登录、身份提供方和首次管理员引导未定义。 | 单独建立 Identity/Bootstrap Feature；在此前不承诺具体 IdP。 | Console 实现前 |
| OQ-004 | Organization 是否为 MVP 用户可见概念，还是仅作为内部默认租户。 | MVP UI 以 Project 为中心，Organization 先保留领域边界。 | Project Feature 前 |
| OQ-005 | Trace 跨服务、乱序 Span 上报后，何时判定 Trace 完成。 | 契约定义显式状态/结束信号与超时收敛规则。 | `001-trace-event-contract` |
| OQ-006 | 幂等键的精确定义、冲突更新和部分成功错误格式未固化。 | 由 Trace 契约统一定义，不在 Controller 中临时决定。 | `001-trace-event-contract` |
| OQ-007 | 遥测接入是否在 v0.1.0 直接暴露 OTLP 端点。 | 首版保证 OTEL 语义映射；OTLP 原生接收是否进入 MVP 另行评审。 | Trace 接入计划前 |
| OQ-008 | 模型费用的价格来源、币种、版本和未知价格行为未定义。 | 费用必须携带币种与 price version，未知时显示不可计算。 | Trace 数据模型前 |
| OQ-009 | Evaluation Worker 的领取、租约、重试和重启恢复语义未定义。 | 使用数据库持久化状态与有界重试，具体状态机写 ADR。 | Evaluation Runner 前 |
| OQ-010 | Dataset JSONL 导入是全量原子还是接受有效行。 | 与批量 Trace 分开决策，并用明确预检/提交语义避免半导入困惑。 | Dataset Feature 前 |
| OQ-011 | Baseline 的唯一范围（Project、Suite、Agent/分支）未定义。 | 建议以 Project + Suite + 命名 Channel 为范围。 | Baseline Feature 前 |
| OQ-012 | GitHub App 的最小权限、回调 URL、凭据轮换与 Check 状态映射未固化。 | 在 GitHub Feature 中形成权限清单和威胁复核。 | GitHub App 注册前 |
| OQ-013 | PRD 建议 Apache License 2.0，但维护者尚未显式确认。 | 不创建 `LICENSE`，等待维护者法律选择。 | 首次公开发布前 |
| OQ-014 | 安全与行为准则的私密联系渠道尚未配置。 | 公开前设置专用安全邮箱或私密报告平台，并替换临时说明。 | 仓库公开前 |

## 关闭规则

关闭问题时记录：结论、批准人/评审记录、决策日期、落地文档链接，以及受影响需求/契约。仅从列表删除不视为完成。
