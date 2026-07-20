# Evaluation Runner 澄清

- Run 创建时复制 Suite revision 与 Dataset Version ID，后续编辑不影响运行。
- 每个 Case 至多一个 active attempt；lease 过期可重领，完成写入以 `(runId,caseId)` 幂等。
- 默认并发 4、Case timeout 60s、Run 上限 10,000 cases；失败预算默认不提前停止。
- Run COMPLETED 表示调度完成，即使包含 FAIL/ERROR Case；基础设施无法继续才为 FAILED。
- CANCELLED 是用户请求且 worker 完成收敛后的终态；取消中可用内部 `CANCELLING` 但公共状态保持 RUNNING + cancellationRequested。
- Agent endpoint 只支持 HTTPS；本地开发 allowlist 可以显式允许 loopback，绝不默认允许任意私网。
- 不无限重试 Agent 业务 4xx/5xx；网络类重试由 Suite 明确配置且默认 0，避免重复费用。
