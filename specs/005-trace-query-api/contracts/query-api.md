# Trace Query API 契约

- `GET /api/v1/projects/{projectId}/traces?from&to&status&environment&serviceName&agent&model&tool&minDurationMs&traceId&cursor&limit`
- `GET /api/v1/projects/{projectId}/traces/{traceId}`
- `GET /api/v1/projects/{projectId}/traces/{traceId}/spans/{spanId}/contents/{input|output|stackTrace}`

列表响应：`items[]`, `nextCursor?`, `queryWindow`。详情响应：`trace`, `spans[]`, `contentAvailability`。Content 响应：`state = NOT_CAPTURED|CAPTURED_EMPTY|AVAILABLE|EXPIRED|DELETED`, `mediaType?`, `value?`。

机器可读事实源为 [`trace-query.openapi.yaml`](trace-query.openapi.yaml)。所有核心响应对象拒绝未知字段；错误使用 `application/problem+json`，包含 machine code、message、requestId 和 field details。契约由 OpenAPI Generator 7.23.0 校验并生成 Java client smoke。
