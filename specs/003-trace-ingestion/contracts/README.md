# Trace Ingestion Contracts

唯一 HTTP 与 payload 契约直接引用：

- [001 OpenAPI](../../001-trace-event-contract/contracts/ingestion.openapi.yaml)
- [001 JSON Schema](../../001-trace-event-contract/contracts/trace.schema.json)

内部稳定端口：

- `authenticate(rawKey) -> AuthenticatedProject | Rejected`；
- `reserve(projectId,key,payloadDigest) -> New | Replay(response) | Conflict`；
- `redact(projectId,normalizedContent) -> Redacted | NotCaptured | Rejected`；
- `write(projectId,normalizedTrace) -> Accepted | Duplicate | SpanConflict`。

端口输入不得包含原始 API Key；write 输入只能包含已脱敏 Content。API consumer/provider tests 必须以 001 fixtures 和 test vectors 为事实源。
