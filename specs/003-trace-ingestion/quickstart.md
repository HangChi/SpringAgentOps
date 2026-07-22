# Trace Ingestion Quick Start

- 状态：Implemented（HTTP slice）；完整持久化链路仍依赖 004 Trace Storage

## 运行验收测试

确保 `JAVA_HOME` 指向 JDK 21，然后在仓库根目录运行：

```powershell
.\mvnw.cmd -pl backend test
```

测试使用真实 MockMvc、Jackson、GZIP 和 001 Schema，外部 Project、Policy、Idempotency 与 Trace Storage 端口使用行为 fake。覆盖 202、207、400、401、409、413、415、429、500、503、并发 replay、secret canary、001 全部正负向 vectors 与模块边界。

## 请求约束

客户端 POST 001 的 [有效请求示例](../001-trace-event-contract/contracts/examples/valid-trace-batch.json) 到 `/api/v1/ingestion/traces:batch`，并设置：

- `Content-Type: application/json`
- `X-SpringAgentOps-Api-Key: <project-scoped-key>`
- `Idempotency-Key: <16-128 safe characters>`
- 可选 `Content-Encoding: gzip`

相同逻辑 payload 重试必须复用同一 key；对象字段顺序、空白和等价时区表示会规范化为相同 digest。修改 payload 后必须使用新 key。

当前模块不会提供临时数据库或绕过端口的内存生产配置。可运行的持久化 Quick Start 在 004 接入 `IdempotencyPort` 与 `TraceWritePort` 后提供。
