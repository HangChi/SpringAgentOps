# Trace Query API 契约草案

- `GET /api/v1/projects/{projectId}/traces?from&to&status&environment&serviceName&agent&model&tool&minDurationMs&traceId&cursor&limit`
- `GET /api/v1/projects/{projectId}/traces/{traceId}`
- `GET /api/v1/projects/{projectId}/traces/{traceId}/spans/{spanId}/contents/{input|output|stackTrace}`

列表响应：`items[]`, `nextCursor?`, `queryWindow`。详情响应：`trace`, `spans[]`, `contentAvailability`。Content 响应：`state = NOT_CAPTURED|AVAILABLE|EXPIRED|DELETED`, `mediaType?`, `value?`。

所有响应对象拒绝未知核心字段；错误使用 machine code、message、requestId 和 field details。正式 Contract Ready 时必须生成并 lint OpenAPI 3.1.1。
