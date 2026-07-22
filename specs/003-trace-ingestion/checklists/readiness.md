# Trace Ingestion Readiness

- Specification：Implemented（需求、边界和验收场景已由自动化测试覆盖）。
- Architecture：ADR-0001 已接受；端口、digest、租约与事务语义已记录。
- Contract：001 provider harness、正负向 vectors 与 HTTP 响应行为已自动验证。
- Implementation：T001–T110 已完成；持久化适配明确留给 004。

- [x] 不复制 001 Schema/OpenAPI。
- [x] 认证、大小、校验、幂等、脱敏、写入顺序明确。
- [x] 测试按纵向 RED→GREEN 排列。
- [x] 维护者批准所有 Gate。
