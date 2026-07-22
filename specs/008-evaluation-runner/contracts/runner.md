# Evaluation Runner Contract

机器可读契约见 [`evaluation-runner.openapi.yaml`](evaluation-runner.openapi.yaml) 与 [`evaluation-run.schema.json`](evaluation-run.schema.json)。API 包含 Suite 创建、列表、读取和修订；`POST /evaluation-runs` + `Idempotency-Key`；Run 列表、详情、Case 结果与幂等取消。

AgentClient：`invoke(SafeEndpoint, CaseInput, deadline, budget) -> AgentResult(outputRef,traceId,tokens,cost,duration) | SafeError`。Evaluator execution 是端口，009 提供实现。错误 code 必须区分 AGENT_TIMEOUT、AGENT_REJECTED、ENDPOINT_BLOCKED、BUDGET_EXCEEDED、INFRASTRUCTURE_ERROR。

实现约束：endpoint 仅允许 HTTPS；创建 Suite 和每次调用前重新解析全部地址；默认拒绝 loopback、私网、link-local、multicast、IPv6 ULA 与 metadata 地址；HTTP redirect 永不跟随。`secretRef` 是外部秘密引用，只写不回显，实际凭据由 `AgentSecretProvider` 在调用时解析。
