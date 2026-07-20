# Trace Storage 技术计划

- 状态：Draft

模块 `trace` 公开应用端口，adapter 包含 PostgreSQL/Flyway 与 ContentStore。表级草案：trace、span、request_idempotency、content_reference、retention_job；真实 DDL 以 Flyway 和 data model 为准。

写入流程：验证已脱敏 marker → stage content → PostgreSQL transaction upsert trace/insert immutable span/record ref/outbox → commit → finalize object。唯一约束负责并发；冲突读取 existing digest 决定 DUPLICATE/CONFLICT。

读取接口在 005 定义；本 Feature 只提供最小 storage port 和测试 probe。安全强制 project_id 进入所有 repository method 与约束。清理 worker 使用 ADR-0004 的 lease/attempt/backoff，不引入消息中间件。

TDD：首次写 → duplicate/concurrent → conflict → out-of-order → content failure atomicity → isolation → partitions/migration → retention/fault recovery。回滚优先停止写入/worker；已应用 DDL 使用向前修复迁移，不执行破坏性 down migration。
