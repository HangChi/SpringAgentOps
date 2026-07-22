# Trace Query API Readiness

- Specification：Implemented。
- Architecture：Project scope、deny-all fallback、query count 与索引已验证。
- Contract：OpenAPI 3.1.1 已校验并通过 generated client smoke。
- Implementation：MySQL 8.4 integration verified。

- [x] 列表、详情、Content 边界与状态明确。
- [x] Project isolation、cursor 与性能预算明确。
- [x] OQ-003 以“测试 fake、生产默认拒绝”关闭 005 范围；规格、架构、契约、测试 Gate 通过。
