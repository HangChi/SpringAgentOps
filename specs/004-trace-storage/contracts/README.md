# Trace Storage Ports

- `TraceStore.write(projectId, NormalizedTraceWrite) -> TraceWriteResult`
- `TraceStore.findDigest(projectId, traceId, spanId)`
- `ContentStore.stage(redactedContent) -> StagedContent`
- `ContentStore.finalize/delete(opaqueReference)`
- `RequestIdempotencyStore.reserve/complete/replay`
- `RetentionPort.claim/complete/fail`

端口 DTO 不引用 JPA/S3 类型、物理路径或原始未脱敏内容。`TraceWriteResult` 只返回 ACCEPTED、DUPLICATE、SPAN_CONFLICT 与安全 code。
