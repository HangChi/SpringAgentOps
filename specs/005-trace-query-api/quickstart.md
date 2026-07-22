# Trace Query API Quick Start

前置条件：MySQL 已执行 Flyway V1–V3；004 已写入 Trace；宿主应用已提供 `ProjectAccessAuthorizer`。未提供 authorizer 时生产默认拒绝全部访问。

生产多实例必须配置同一份至少 32 字节的 cursor HMAC secret：

```yaml
springagentops:
  trace:
    query:
      cursor-secret: ${TRACE_QUERY_CURSOR_SECRET_BASE64}
```

查询最近 24 小时（`from`/`to` 均省略），或显式传入不超过 30 天的 UTC 窗口：

```bash
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/projects/project-alpha/traces?limit=50&status=ERROR"
```

沿原响应的 `nextCursor` 翻页时必须保持 Project、过滤条件和时间窗口完全一致。详情与 Content 分开读取：

```bash
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/projects/project-alpha/traces/$TRACE_ID"
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/projects/project-alpha/traces/$TRACE_ID/spans/$SPAN_ID/contents/output"
```

列表不包含 Span 或 Content payload；Content 响应带 `Cache-Control: no-store, private`。未采集、已采集空值、可用、过期和已删除分别返回 `NOT_CAPTURED`、`CAPTURED_EMPTY`、`AVAILABLE`、`EXPIRED`、`DELETED`；暂存或对象临时不可读返回 503。
