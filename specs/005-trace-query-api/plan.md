# Trace Query API 技术计划

模块 `trace` 的 query application service 通过 `TraceQueryRepository` 读取投影，不暴露 JDBC/JPA 类型。REST `/api/v1/projects/{projectId}/traces`、`/{traceId}`、`/spans/{spanId}/contents/{slot}` 由 OpenAPI 3.1.1 定义。

查询顺序：authenticate principal → authorize Project → validate filters/cursor → scoped repository projection → map safe DTO。列表使用一条显式投影 SQL；详情固定使用 Trace、Span、Content 状态三条 SQL。Content endpoint 先用 Project + Trace + Span 定位 opaque reference，再从 `ContentStore` 读取；所有内容响应禁止缓存。

V3 migration 为 Trace/Span 增加可索引查询投影并回填 V2 数据。测试顺序为 empty/list → filter → cursor → detail tree → orphan → content states → IDOR → cursor tamper → query-count/performance；数据库与 HTTP 测试使用 MySQL 8.4 Testcontainers，只有 authorizer 为 fake。回滚时可禁用 routes；V3 为向前兼容的加列/加索引迁移。
