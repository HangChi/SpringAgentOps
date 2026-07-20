# Trace Ingestion Readiness

- Specification：Ready for maintainer review（需求、边界、验收场景完整；待批准澄清）。
- Architecture：Pending ADR-0001 与端口/事务评审。
- Contract：001 已 Ready；内部端口与 provider harness 待自动验证。
- Implementation：Not ready；必须先通过前三 Gate。

- [x] 不复制 001 Schema/OpenAPI。
- [x] 认证、大小、校验、幂等、脱敏、写入顺序明确。
- [x] 测试按纵向 RED→GREEN 排列。
- [ ] 维护者批准所有 Gate。
