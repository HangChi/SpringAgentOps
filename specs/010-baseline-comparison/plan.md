# Baseline Comparison 技术计划

`evaluation` 模块包含 Baseline pointer aggregate 和 pure ComparisonEngine。设置 baseline 事务内验证 Project/Suite/Run/Dataset，使用 expected version，并发冲突 409。ComparisonEngine 读取不可变 Run result projections，生成 versioned result 后持久化。

TDD：set baseline → optimistic replace/audit → same-version compare → mismatch → each metric → zero/missing/currency → case classification property → idempotent persistence → 10k performance。计算引擎不依赖数据库/HTTP，可用 golden fixtures；应用层用集成测试。

回滚停止新 comparison；历史结果按 algorithm version 继续可读，不重算覆盖。
