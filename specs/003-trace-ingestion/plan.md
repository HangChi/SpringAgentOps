# Trace Ingestion 技术计划

- 状态：Implemented
- 模块：`backend/src/main/java/io/springagentops/ingestion`

```text
HTTP bytes → size/gzip guard → authentication → envelope parser
→ request idempotency reservation → item schema/semantic validation
→ server redaction → span idempotency/write port → response aggregation
```

模块公开入站为 HTTP Controller，公开出站端口为 `ProjectKeyAuthenticator`、`RedactionPolicyPort`、`IdempotencyPort`、`TraceWritePort`、`IngestionEventPort`。不得依赖 trace/project/policy Repository。

错误分为整体请求错误和 item error；事务边界按单 Trace 或可证明原子的 item group，207 不回滚已接受 item。Idempotency 需要原子状态 `RESERVED/COMPLETED` 与租约恢复，重复调用等待已有完成结果但必须有超时。

安全：流式解压计数、JSON depth/token 限制、API Key 安全解析、redirect 无关、服务端再次脱敏、日志 allowlist。指标只带 status/code，不带 Project、Trace 或内容。

TDD 切片：401 → valid 202 → schema 400 → item 207 → same-key replay → 409 → redaction-before-write → gzip bomb → rate limit → concurrency/fault injection。每片使用真实 HTTP/serializer，外部端口使用行为 fake。

回滚：禁用 ingestion route；无数据迁移。与 004 集成前不能声明可运行纵向链路。
