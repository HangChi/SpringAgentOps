# Baseline Comparison 技术计划

实现位于 `evaluation` 模块：纯 `ComparisonEngine` 负责确定性聚合，`JdbcBaselineComparisonManagement` 负责 Project 范围、事务、乐观锁、幂等和不可变结果持久化，REST Controller 暴露 Baseline 与 Comparison 资源。

交付顺序采用 TDD：指标引擎 → baseline pointer/audit → comparison persistence/idempotency → Runner measurement 字段 → REST → OpenAPI/JSON Schema → 10k 性能 → 全量验证。V7 迁移新增 baseline、comparison 表，并为 Case execution 增加币种及 Tool error measurement。

历史 Comparison 永不随 baseline pointer 替换而重算；未来算法变更提升 `algorithmVersion`，旧结果继续按原版本读取。
