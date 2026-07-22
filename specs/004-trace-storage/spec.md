# Feature Specification：Trace Storage

- Feature ID：`004-trace-storage`
- 状态：Implemented
- 创建日期：2026-07-21
- 依赖：001、003、ADR-0001、ADR-0003、ADR-0004

## 目的与范围

为已认证、已校验、已脱敏的 Trace 写命令提供 Project 隔离、并发幂等、迟到 Span 聚合、可替换 ContentStore 和保留清理。包含 MySQL-first `TraceStore`、Flyway、普通 InnoDB 表、content reference、request/span idempotency 与清理 worker；不包含 HTTP ingestion、查询 API 展示、Console、物理分区或分析型 ClickHouse。

## 需求

- **FR-TS-001** 原子保存 Trace 元数据与 Span，业务键为 `(projectId, traceId, spanId)`。
- **FR-TS-002** 相同规范 digest 返回 DUPLICATE，不同 digest 返回 SPAN_CONFLICT，首次值不可覆盖。
- **FR-TS-003** 支持跨服务、乱序父 Span、迟到 Span 与单向 completion 聚合。
- **FR-TS-004** 大型 CAPTURED Content 通过 `ContentStore` 保存，公共模型只持有不暴露物理路径的 reference。
- **FR-TS-005** 数据库事务失败不得留下可被查询的孤立 content；对象写入失败不得提交引用。
- **FR-TS-006** 实现 Project 范围 request idempotency 状态与首次响应至少 24 小时保留。
- **FR-TS-007** MySQL 8.0+ Trace/Span 使用普通 InnoDB 表和 `utf8mb4`；精确标识符与 digest 使用二进制类型或明确的二进制排序规则，以 `project_id` 与时间/业务标识组成复合索引；Flyway 迁移可在空库和前一版本数据上安全执行。MVP 不启用物理分区。
- **FR-TS-008** Trace metadata、content、idempotency 使用独立保留周期；清理 Trace 时关联 content 最终必须删除。
- **FR-TS-009** Evaluation 引用的 Trace 删除后不得破坏已保存的 evaluation result summary。
- **FR-TS-010** 公开 `TraceStore`/`ContentStore` 接口，领域层不得依赖 JPA、S3 或文件路径。
- **NFR-TS-REL-001** 并发写入通过数据库唯一约束和事务收敛，不依赖进程锁。
- **NFR-TS-SEC-001** 所有查询/写入 key 必含 Project scope；只接受已脱敏 Content。
- **NFR-TS-TEST-001** Testcontainers、故障注入、迁移、并发与清理测试按纵向 TDD 实施。

## 验收场景

1. 首次 Span 保存 ACCEPTED；相同并发副本均收敛为一次值和 DUPLICATE。
2. 同业务键不同 digest 返回冲突且原值不变。
3. child 先于 parent 到达后仍形成正确关系；迟到 Span 不使 COMPLETE 倒退。
4. ContentStore 失败时数据库无 reference；事务失败后 orphan 被补偿清理。
5. Project A 不能读取/覆盖 Project B 相同 traceId。
6. retention 按有界批次删除 Trace 与 content，任务可恢复且 Evaluation summary 仍存在。
7. Flyway 在全新与前一版本 MySQL 数据库可重复验证；列表/详情查询计划命中 Project/时间复合索引，回滚说明完整。

完成需 ADR-0003 Accepted、ADR-0004 对可靠清理适用范围获批、四 Gate 和 MySQL 8.0+ 集成测试通过。
