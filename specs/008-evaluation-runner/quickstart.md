# Evaluation Runner Quick Start

前置条件：MySQL 已执行 Flyway V1–V5；宿主应用提供 `EvaluationProjectAuthorizer`、需要秘密时提供 `AgentSecretProvider`，使用 evaluator ref 时提供 `Evaluator`。缺少 authorizer 时生产默认拒绝全部评测 API 访问。

1. 通过 007 API 导入并发布 Dataset Version。
2. `POST /api/v1/projects/{projectId}/evaluation-suites` 创建 Suite。endpoint 必须是 HTTPS；`secretRef` 仅保存外部秘密引用且不会出现在响应或审计中。省略 limits 时采用并发 4、超时 60 秒、单次尝试和平台硬上限。
3. 携带唯一 `Idempotency-Key` 调用 `POST /api/v1/projects/{projectId}/evaluation-runs`。响应为 `202 Accepted` 和持久化的 `PENDING` Run；重复同一 key/suite 返回同一 Run。
4. 轮询 Run 详情和 `/cases`。进度始终满足 `total = pending + running + passed + failed + error + cancelled`；单 Case 的 Agent 错误不会阻止其他 Case。
5. 调用 `POST /api/v1/projects/{projectId}/evaluation-runs/{runId}:cancel`。未领取任务立即取消，运行中 attempt 以 attempt key 协作收敛。

验证命令：

```bash
./mvnw test
```

`HttpAgentClientWireMockTest` 验证响应上限和禁止 redirect；`MysqlEvaluationRunnerIntegrationTest` 使用 Testcontainers MySQL 验证快照、幂等、错误隔离、并发上限、租约恢复、取消、预算和进度不变量。本地 loopback 只可通过 `springagentops.evaluation.allowed-loopback-hosts` 显式放行，仍必须使用受信任的 HTTPS 证书。
