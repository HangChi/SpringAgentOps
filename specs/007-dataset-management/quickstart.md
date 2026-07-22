# Dataset Management Quick Start

前置条件：MySQL 已执行 Flyway V1–V4；宿主应用已提供 `DatasetProjectAuthorizer`。未提供 authorizer 时生产默认拒绝所有 Dataset 读写。

默认导入上限为 10,000 cases、50 MiB/文件、1 MiB/行、100 层 JSON、50 tags 和 64 KiB metadata；可通过以下配置收紧：

```yaml
spring-agentops:
  dataset:
    max-cases: 10000
    max-file-bytes: 52428800
    max-line-bytes: 1048576
    max-json-depth: 100
    max-tags: 50
    max-metadata-bytes: 65536
    max-validation-errors: 100
```

创建 Dataset，并记下响应中的 `id`：

```bash
curl -sS -X POST \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"Regression set","description":"release checks"}' \
  "http://localhost:8080/api/v1/projects/$PROJECT_ID/datasets"
```

准备 `cases.jsonl`，每个非空物理行一个 Test Case：

```jsonl
{"id":"case-001","name":"hello","input":{"message":"hello"},"expectedOutput":{"reply":"hi"},"metadata":{},"tags":["smoke"],"enabled":true}
{"id":"case-002","name":"empty","input":null,"metadata":{"priority":2},"tags":["edge"],"enabled":true}
{"id":"case-003","name":"disabled","input":[1,2],"metadata":{},"tags":[],"enabled":false}
```

原子导入 Draft v1、发布并稳定导出：

```bash
curl -sS -X POST \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: import-001" \
  -H "Content-Type: application/x-ndjson;version=1" \
  --data-binary @cases.jsonl \
  "http://localhost:8080/api/v1/projects/$PROJECT_ID/datasets/$DATASET_ID/versions/import"

curl -sS -X POST -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/projects/$PROJECT_ID/datasets/$DATASET_ID/versions/1/publish"

curl -sS -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/projects/$PROJECT_ID/datasets/$DATASET_ID/versions/1/export" \
  -o exported.jsonl
```

重复 `Idempotency-Key` 与相同字节返回原 Version；相同 key 配不同 payload 返回 `IDEMPOTENCY_CONFLICT`。导入含非法第 17 行的文件会返回 `line: 17`、JSON Pointer `path` 和稳定 `code`，且不会创建 Version/Test Case。归档 Dataset 后历史版本仍可读取和导出，但所有修改均返回冲突。
