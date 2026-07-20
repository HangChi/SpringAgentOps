# Trace Ingestion Quick Start（规格预览）

- 状态：Draft；服务尚未实现

使用 001 的 [有效请求示例](../001-trace-event-contract/contracts/examples/valid-trace-batch.json)，携带 Project API Key 和唯一 Idempotency-Key POST 到 `/api/v1/ingestion/traces:batch`。重复测试必须复用完全相同 body/key；修改 body 后使用新 Key。

开发期验收通过 HTTP stub ports 启动 Ingestion slice，验证 202、207、409、GZIP 413 和 secret canary。完整持久化 Quick Start 在 004 后提供。
