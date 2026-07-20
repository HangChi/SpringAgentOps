# Evaluation Runner 技术计划

`evaluation` 模块包含 Suite/Run aggregate、persistent job state、worker 与 AgentClient port。PostgreSQL + ADR-0004 lease/outbox，不引入 Kafka。Case claim 使用 `SKIP LOCKED`/等价原子机制，所有副作用带 run/case attempt key。

执行：authorize/create snapshot → outbox → worker claim → resolve safe endpoint → invoke with timeout/size/budget → persist output/Trace → invoke evaluator ports → update case → aggregate/progress。endpoint 验证在配置与每次连接解析后执行，禁止自动 redirect。

TDD：suite snapshot → async happy path → case failure isolation → idempotent create → concurrency → lease recovery → cancel → SSRF matrix → budgets → progress consistency。回滚停止 worker，已存在 Run 保留并明确暂停/失败状态。
