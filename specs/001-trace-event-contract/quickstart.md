# Trace Event Contract Quick Start

- Feature ID：`001-trace-event-contract`
- 状态：Draft
- 目的：演示契约，不表示服务端已经实现

## 1. 查看契约

- HTTP：[contracts/ingestion.openapi.yaml](contracts/ingestion.openapi.yaml)
- 数据模型：[contracts/trace.schema.json](contracts/trace.schema.json)
- OTel 映射：[contracts/opentelemetry-mapping.md](contracts/opentelemetry-mapping.md)
- 有效示例：[contracts/examples/valid-trace-batch.json](contracts/examples/valid-trace-batch.json)

## 2. 请求示例

实现可用后，客户端以 Project API Key 和唯一 Idempotency-Key 上报：

```bash
curl --request POST \
  --url http://localhost:8080/api/v1/ingestion/traces:batch \
  --header 'Content-Type: application/json' \
  --header 'X-SpringAgentOps-Api-Key: <project-api-key>' \
  --header 'Idempotency-Key: 019f80b0-5d94-7c70-bb18-01cc624eae11' \
  --data-binary @contracts/examples/valid-trace-batch.json
```

不要把真实 API Key 写入示例、Shell history、Issue 或测试 fixture。

## 3. 成功响应

所有 Trace/Span 被接受或识别为完全重复时返回 `202 Accepted`：

```json
{
  "requestId": "019f80b2-4a8e-75a6-9510-cf09d96341e0",
  "schemaVersion": "1.0.0",
  "summary": {
    "acceptedTraces": 1,
    "duplicateTraces": 0,
    "rejectedTraces": 0,
    "acceptedSpans": 3,
    "duplicateSpans": 0,
    "rejectedSpans": 0
  },
  "traces": [
    {
      "index": 0,
      "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
      "status": "ACCEPTED",
      "acceptedSpans": 3,
      "duplicateSpans": 0,
      "rejectedSpans": 0,
      "errors": []
    }
  ]
}
```

## 4. 部分成功

如果 Batch 外壳有效，但某个 item 无效，服务端返回 `207 Multi-Status`。调用方只能重试被拒绝且已经修正的 Span；重试时必须使用新的 Idempotency-Key，因为请求体已改变。

完整示例见 [partial-response.json](contracts/examples/partial-response.json)。

## 5. 安全重试

网络超时或 503 时：

1. 保留完全相同的未压缩 JSON payload；
2. 复用原 Idempotency-Key；
3. 使用有界指数退避；
4. 不因重试而打开内容采集；
5. 收到 409 时停止重试并报告客户端 Key 复用错误。

相同 Key 与相同 payload 会重放首次响应。改变 payload 后必须使用新 Key。

## 6. GZIP

使用 GZIP 时设置：

```http
Content-Type: application/json
Content-Encoding: gzip
```

压缩体不得超过 2 MiB，解压后不得超过 10 MiB。客户端应在加入队列前检查未压缩体积，并在压缩后检查传输体积。

## 7. 内容采集

默认使用：

```json
{
  "state": "NOT_CAPTURED"
}
```

显式开启采集后才发送 `CAPTURED` 与 `value`。服务端仍会重新执行 Project 脱敏策略。空字符串表示“已采集且内容为空”，与 NOT_CAPTURED 不同。

## 8. 契约校验

仓库引入 JSON Schema/OpenAPI 校验工具后，CI 必须执行等价命令：

```text
validate trace.schema.json against Draft 2020-12 metaschema
validate valid-trace-batch.json against $defs.TraceBatch
parse and lint ingestion.openapi.yaml
resolve every external $ref
validate response examples against their schemas
```

具体工具和命令将在项目构建系统初始化后写入本文件；在此之前，契约可使用任何兼容 OpenAPI 3.1.1 与 JSON Schema Draft 2020-12 的标准工具验证。
