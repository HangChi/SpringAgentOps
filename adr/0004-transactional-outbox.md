# ADR-0004：可靠异步处理采用 Transactional Outbox 与后台 Worker

- 状态：Accepted
- 日期：2026-07-20
- 接受日期：2026-07-22
- 决策者：项目维护者（004 Trace Storage 实施批准）

## 背景

Trace 接收后的派生处理、Evaluation Run、通知和 GitHub Check 更新需要异步执行。MVP 不引入 Kafka，但业务状态和任务触发之间仍需避免双写丢失。

## 决策

业务状态与 Outbox 记录在同一个 InnoDB 事务中提交。后台 Worker 使用可恢复的领取/租约机制处理记录，并通过 `SELECT ... FOR UPDATE SKIP LOCKED` 或经集成测试证明等价的原子机制领取队列记录。消费者必须幂等，并记录尝试次数、下一次执行时间和最终失败原因；若部署 MySQL 复制，必须使用 row-based replication，避免 `SKIP LOCKED` 与 statement-based replication 的不安全组合。

Outbox 不是无限重试队列。每类任务必须定义最大尝试、退避、超时、取消和人工恢复语义。

## 理由

- 避免“业务提交成功但任务未发布”的双写窗口。
- 不增加消息中间件部署负担。
- 任务状态与审计可在同一数据库中查询和恢复。

## 后果

正面：可靠性和本地运维之间取得平衡。

负面：需要轮询/通知、锁竞争、清理和死信治理；不能承诺严格 exactly-once，副作用仍需幂等。

## 备选方案

- 事务提交后直接执行：故障会丢任务且增加请求延迟。
- 内存队列：重启丢失，不满足 Evaluation 恢复要求。
- Kafka/RabbitMQ：能力更强，但 MVP 复杂度过高。

## 合规验证

- 故障注入覆盖提交前、提交后、处理前和副作用后崩溃。
- 重复领取不会创建重复 Evaluation Case 或 GitHub Check 副作用。
- Worker backlog、重试与最终失败可观测。

004 Trace Storage 已以 MySQL 8.4 Testcontainers 验证事务内 Outbox 写入、`SKIP LOCKED`
租约领取、最大尝试/退避/死信状态以及 finalize/delete 故障恢复。

012 GitHub App Foundation 复用该决策：可信 Delivery、最小 inbox 与 outbox 同事务写入，
worker 以 Delivery ID 作为发布幂等键；Testcontainers 覆盖首次发布失败后的租约重试、
并发重复 webhook 只产生一个事件，以及终态记录到期清理。
