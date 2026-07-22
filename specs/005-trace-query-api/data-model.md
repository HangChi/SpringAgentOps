# Trace Query Projection Data Model

005 不创建独立聚合，只为 004 的写模型增加显式读取投影。

## `trace_record` V3 投影

`service_name`、`environment_name`、`agent_name`、`status_code`、`duration_ms`、`token_count`、`estimated_cost`、`estimated_cost_status` 由 `JdbcTraceStore` 在写入时维护；迁移会从 V2 JSON/Span 数据回填。列表只读取这些列，不读取 `trace_metadata_json`、Span JSON 或 Content。

Project + 时间稳定排序使用 `(project_id, started_at DESC, external_trace_id)`；状态、服务、环境和 Agent 各有 Project + filter + time 复合索引。

## `span_record` V3 投影

`agent_name`、`model_name`、`tool_name`、`input_tokens`、`output_tokens`、`reasoning_tokens` 从 canonical Span attributes 提取。模型和 Tool 过滤通过带 Project 和 Trace 关联的 `EXISTS` 查询完成。

## Content

数据库只保存 Project-scoped opaque reference 和生命周期状态；字节仍由 `ContentStore` 管理。详情只返回公开 availability，不返回 opaque reference。按需 endpoint 在确认 Project、Trace、Span 和 slot 后才读取对象，并禁止共享缓存。
