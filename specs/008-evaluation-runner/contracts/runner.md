# Evaluation Runner Contract

API 草案：Suite CRUD；`POST /evaluation-runs` + Idempotency-Key；`GET /evaluation-runs/{id}`；`POST /{id}:cancel`。

AgentClient：`invoke(SafeEndpoint, CaseInput, deadline, budget) -> AgentResult(outputRef,traceId,tokens,cost,duration) | SafeError`。Evaluator execution 是端口，009 提供实现。错误 code 必须区分 AGENT_TIMEOUT、AGENT_REJECTED、ENDPOINT_BLOCKED、BUDGET_EXCEEDED、INFRASTRUCTURE_ERROR。
