# Trace Ingestion Contracts

唯一 HTTP 与 payload 契约直接引用：

- [001 OpenAPI](../../001-trace-event-contract/contracts/ingestion.openapi.yaml)
- [001 JSON Schema](../../001-trace-event-contract/contracts/trace.schema.json)

内部稳定端口：

- `authenticate(rawKey) -> AuthenticatedProject | Rejected`；
- `check(authenticatedProject) -> Allowed | Rejected(retryAfterSeconds)`；
- `reserve(projectId,key,payloadDigest,retention,lease) -> Reserved | Pending(response) | Replay(response) | Conflict`；
- `complete(reservation,response)` 只绑定 202/207 终态，失败路径使用 `abandon(reservation)` 允许原 payload 重试；
- `redact(projectId,normalizedContent) -> Redacted | NotCaptured | Rejected`；
- `write(projectId,normalizedTrace) -> Accepted | Duplicate | SpanConflict`。

端口输入不得包含原始 API Key；write 输入只能包含已脱敏 Content。API consumer/provider tests 必须以 001 fixtures 和 test vectors 为事实源。

请求 digest 算法标识为 `sha-256:v1`：递归排序 JSON object 字段、保持 array 顺序，并把契约时间字段规范化为 UTC instant 后计算 SHA-256。请求预留至少保留 24 小时，`Pending` 最多等待配置的 replay timeout；租约参数允许 004 在持有者故障后恢复。

事务边界按单个 Trace write command；207 不回滚已接受 Trace。004 的实现必须用 Span 唯一约束收敛 `(projectId, traceId, spanId)` 并将请求终态完成与持久化协调为可恢复操作。事件只在 write 返回 ACCEPTED 后发布安全摘要。
