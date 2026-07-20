# Architecture Ready Checklist

- Feature：`001-trace-event-contract`
- Gate 状态：Passed（2026-07-21）

- [x] 契约与后续 ingestion/policy/trace/project 模块责任已划分。
- [x] 校验、幂等、脱敏、持久化的数据流顺序明确。
- [x] 跨服务、乱序、迟到 Span 与 Trace 完成规则明确。
- [x] 请求级与 Span 级幂等、并发收敛和冲突语义明确。
- [x] 整体错误与 item 错误策略明确。
- [x] 兼容、版本、迁移和回滚策略明确。
- [x] 压缩炸弹、内容泄露、字段走私和跨 Project 风险有缓解方案。
- [x] 测试策略覆盖 Schema、OpenAPI、语义、安全和实现契约。
- [x] ADR-0002（OpenTelemetry event model）已 Accepted。
- [x] ADR-0003（PostgreSQL-first TraceStore）已 Accepted 或被替代。
- [x] 安全评审完成 TM-001、003、006–009、012、013、019 覆盖确认，证据见 [安全评审](security-review.md)。
- [x] 维护者批准 Architecture Ready。
