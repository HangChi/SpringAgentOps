# Trace Storage 技术计划

- 状态：Completed（2026-07-22）

模块 `trace` 公开应用端口，adapter 包含 MySQL 8.0+/InnoDB/Flyway 与 ContentStore。表级草案：trace、span、request_idempotency、content_reference、retention_job；真实 DDL 以 Flyway 和 data model 为准。Trace/Span 使用普通表，不启用物理分区；精确标识符与 digest 使用二进制类型或明确的二进制排序规则。

写入流程：验证已脱敏 marker → stage content → InnoDB transaction insert immutable trace/span + content reference + outbox → duplicate key 时读取 existing digest 并决定 DUPLICATE/SPAN_CONFLICT → commit → finalize object。数据库联合唯一约束负责并发收敛，首次值不得覆盖。

读取接口在 005 定义；本 Feature 只提供最小 storage port 和测试 probe。安全强制 `project_id` 进入所有 repository method、唯一约束和查询访问路径。清理 worker 使用 ADR-0004 的 lease/attempt/backoff，按主键或时间游标执行有界批次，不引入消息中间件。

TDD：首次写 → duplicate/concurrent → conflict → out-of-order → content failure atomicity → isolation → fresh/upgrade migration → composite-index query plan → bounded retention/fault recovery。回滚优先停止写入/worker；已应用 DDL 使用向前修复迁移，不执行破坏性 down migration。
