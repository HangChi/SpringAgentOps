# Dataset JSONL Contract v1

每个非空行：`{"id"?,"name","input","expectedOutput"?,"metadata":{},"tags":[],"enabled":true}`。未知核心字段拒绝；`id` 缺失时服务端生成，提供时在目标 Dataset Version 内唯一。

错误：`line`, `path` (JSON Pointer), `code`, `message`。code 至少包含 `INVALID_JSON`、`REQUIRED`、`TYPE`、`LIMIT`、`DUPLICATE_ID`、`UNSUPPORTED_VERSION`、`UNKNOWN_FIELD`。导出第一行不使用私有 header；format version 使用 `application/x-ndjson;version=1` 声明。

导出按 `id` 的 UTF-8/二进制顺序稳定排序，字段顺序固定为 `id`、`name`、`input`、可选 `expectedOutput`、`metadata`、`tags`、`enabled`，行尾统一为 LF。机器可校验的单行 Schema 与 REST 契约分别见 `test-case.schema.json` 和 `dataset.openapi.yaml`。
