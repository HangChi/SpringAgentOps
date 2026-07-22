# Trace Storage 澄清

- 状态：Accepted；日期：2026-07-21；接受日期：2026-07-22

- MVP 的 Trace/Span 使用普通 InnoDB 表，不启用物理分区；以 `project_id` 与时间/业务标识组成复合索引。达到表/索引规模、查询延迟或清理成本 SLO 退出条件后，必须通过基准测试和新 ADR 决定分区、归档或 ClickHouse。
- 规范 Span digest 算法版本化，基于 001 规范模型，不包含数据库 ID、接收时间或物理 content location。
- Trace completion 只从 IN_PROGRESS 向 COMPLETE；内部 TIMED_OUT 属于后续查询/聚合策略，迟到 Span 仍接受。
- ContentStore 首版提供本地文件实现与 S3-compatible 接口；对象 key 使用随机不可猜 ID，不含 Project/Trace/Span 明文。
- 对象存储与 MySQL 无分布式事务：先写临时对象、InnoDB 事务提交引用后 finalize；失败对象进入有界补偿清理。
- Trace metadata 默认 30 天、Content 7 天、request idempotency 至少 24 小时；均可按 Project 策略缩短/延长但不得违反引用不变量。
- 删除采用可恢复的有界批次 job，按主键或时间游标推进，先标记/解除引用再删对象；失败重试并可观测，不承诺一次事务完成全部对象删除。
