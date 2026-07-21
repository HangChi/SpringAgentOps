# Trace Storage 数据模型

| Aggregate/entity | Key | Core invariants |
|---|---|---|
| Trace | projectId + externalTraceId | completion 单向；时间范围覆盖已知 spans |
| Span | projectId + traceId + spanId | immutable；canonicalDigest 固定 |
| ContentReference | opaque id | project scoped；redacted；无物理 URL 外泄 |
| RequestIdempotency | projectId + key | payloadDigest 与 firstResponse 固定；expiresAt ≥24h |
| RetentionJob | type + row-cursor/object batch | lease、attempt、nextAttempt、terminal error |

Trace/Span 使用内部 UUIDv7 主键与外部 OTel IDs 分离。MySQL 中 UUID、OTel ID、digest 和幂等键使用二进制类型或明确的二进制排序规则以保证精确比较。Attributes 使用受限 JSON，并为常用过滤字段建立显式列和以 `project_id` 开头的复合索引，禁止任意 JSON path 全表扫描成为默认查询。

状态：Trace `IN_PROGRESS/COMPLETE/TIMED_OUT`；content `STAGED/AVAILABLE/DELETE_PENDING/DELETED`；idempotency `RESERVED/COMPLETED/EXPIRED`。所有跨状态转换必须可重复执行。
