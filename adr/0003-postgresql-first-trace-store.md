# ADR-0003：MVP 采用 PostgreSQL-first TraceStore

- 状态：Proposed
- 日期：2026-07-20
- 决策者：待项目维护者评审

## 背景

Trace/Span 数据增长快，长期可能更适合 ClickHouse 等分析存储；但 MVP 的首要目标是自托管简单、事务可靠并完成纵向切片。强制额外数据库会增加部署和贡献成本。

## 决策

MVP 使用 PostgreSQL 分区表保存 Trace/Span，并通过 `TraceStore` 应用接口隔离存储实现。大型内容通过独立 `ContentStore` 保存，不进入 Trace 列表查询。

默认部署只要求 PostgreSQL 和本地文件 ContentStore；S3 兼容 ContentStore 可选。ClickHouse 仅作为后续候选，不在 MVP 强制部署。

## 理由

- 与 Project、策略、审计和 Outbox 共用一种可靠基础设施。
- Testcontainers、本地开发和备份路径成熟。
- 分区、保留策略和查询约束足以验证早期产品。

## 后果

正面：部署简单，事务和测试一致，早期运维成本低。

负面：大规模聚合和长期保留可能受限；必须监控分区规模、查询延迟和清理成本，避免存储实现细节泄漏到领域层。

## 备选方案

- MVP 直接使用 ClickHouse：查询能力强，但新增部署、事务和贡献门槛。
- 所有内容存 PostgreSQL：实现直接，但大字段影响查询、备份和保留清理。

## 退出条件

当分区维护、写入吞吐、聚合延迟或成本持续超出已定义 SLO 时，基于基准测试提交新的存储 ADR；不得仅凭预期规模提前迁移。
