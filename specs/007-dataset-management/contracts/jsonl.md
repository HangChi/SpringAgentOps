# Dataset JSONL Contract v1

每个非空行：`{"id"?,"name","input","expectedOutput"?,"metadata":{},"tags":[],"enabled":true}`。未知核心字段拒绝；`id` 缺失时服务端生成，提供时在目标 Dataset Version 内唯一。

错误：`line`, `path` (JSON Pointer), `code`, `message`。code 至少包含 `INVALID_JSON`、`REQUIRED`、`TYPE`、`LIMIT`、`DUPLICATE_ID`、`UNSUPPORTED_VERSION`。导出第一行不使用私有 header；format version 通过 media type 参数或请求显式声明。
