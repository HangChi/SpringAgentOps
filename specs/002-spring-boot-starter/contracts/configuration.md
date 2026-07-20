# Spring Boot Starter 配置契约

- Prefix：`springagentops`
- 版本：`1.0.0-draft`
- 兼容规则：同一主版本只新增可选 key；删除、重命名、默认值语义改变需要主版本

| Property | Type | Default | Validation / semantics |
|---|---|---|---|
| `enabled` | boolean | `false` | false 时零 listener、线程与网络副作用 |
| `endpoint` | URI | none | enabled 时必填；生产非 loopback 必须 HTTPS；禁止 user-info |
| `api-key` | secret string | none | enabled 时必填；16–512 chars；永不显示 |
| `environment` | string | none | enabled 时必填；匹配 001 Resource environment |
| `service-name` | string | `${spring.application.name}` | 无法解析时 fail fast |
| `export.interval` | Duration | `5s` | 100 ms–5 min |
| `export.gzip` | boolean | `true` | true 时发送 gzip header |
| `export.batch.max-traces` | int | `50` | 1–100 |
| `export.batch.max-spans` | int | `512` | 1–5000，仍受每 Trace 1000 限制 |
| `export.queue.capacity` | int | `8192` | 1–1,000,000；启动后固定 |
| `export.queue.full-policy` | enum | `DROP_OLDEST` | `DROP_OLDEST` / `DROP_NEWEST` |
| `export.retry.max-attempts` | int | `3` | 1–10，包含首次请求 |
| `export.retry.initial-backoff` | Duration | `500ms` | 10 ms–1 min |
| `export.retry.max-backoff` | Duration | `5s` | ≥ initial，≤5 min |
| `export.retry.jitter` | decimal | `0.2` | 0–1 |
| `shutdown-timeout` | Duration | `2s` | 0–30 s |
| `capture.content` | boolean | `false` | false 时不读取敏感 content accessor |
| `capture.redaction.fixed-field-names` | string list | default sensitive names | case-insensitive |
| `capture.redaction.json-path` | string list | empty | 启动时编译；非法规则 fail fast |
| `capture.redaction.header-names` | string list | auth/cookie keys | case-insensitive |
| `capture.redaction.query-parameter-names` | string list | token keys | case-insensitive |
| `capture.redaction.regex` | string list | empty | 启动时编译并限制复杂度 |

环境变量推荐使用 `SPRINGAGENTOPS_API_KEY`。configuration metadata 必须包含所有 key、类型、描述、默认值和 enum 提示，但不得包含运行时 secret。

## 配置失败 code

| Code | Condition |
|---|---|
| `ST_CONFIG_REQUIRED` | enabled 时必需属性缺失 |
| `ST_CONFIG_RANGE` | 数值/Duration 超界 |
| `ST_CONFIG_ENDPOINT` | URI 非法、含 user-info 或违反 HTTPS 规则 |
| `ST_CONFIG_REDACTION_RULE` | 脱敏规则无法安全编译 |
| `ST_CONFIG_COMPATIBILITY` | 运行时版本不在支持矩阵 |

错误消息只允许出现 code 与属性名，不得出现属性值。
