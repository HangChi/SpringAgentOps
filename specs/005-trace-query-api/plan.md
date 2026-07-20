# Trace Query API 技术计划

模块 `trace` 的 query application service 通过 read repository 投影，不暴露 JPA entity。REST `/api/v1/projects/{projectId}/traces`、`/{traceId}`、`/spans/{spanId}/contents/{slot}` 将形成 OpenAPI。

查询顺序：authenticate principal → authorize Project → validate filters/cursor → scoped repository projection → map safe DTO。列表与详情使用显式列和索引；content endpoint 经 opaque reference 和 Project join 后流式返回。

TDD：empty/list → filter → cursor → detail tree → orphan → content states → IDOR → cursor tamper → query-count/performance。使用真实数据库与 HTTP，只有 authorizer 为 fake。回滚可禁用 routes，不修改写模型。
