# React Trace Console 设计与技术计划

React + TypeScript + Vite + TanStack Query；OpenAPI client 为数据入口，URL 为过滤事实源。功能结构：`trace-list`、`trace-detail`、`span-inspector`、`shared/api`，不允许组件直接拼 REST URL。

```text
Trace list:  [time + filters] [result table] [cursor]
Trace detail:
┌ execution tree ┬ shared time ruler / waterfall ┐
└────────────────┴────────────────────────────────┘
                                  ┌ inspector ┐
```

设计 token 集中定义颜色、type、spacing、focus、duration；签名时间脊线只在详情使用，其他页面保持克制。虚拟化数据模型为 flat rows + depth/parent index，选择状态由 URL hash 或页面 state 管理。

TDD：empty list → filtered results → URL restoration → detail tree → synchronized selection → content states/lazy load → error recovery → keyboard/a11y → 1000-span performance。使用 MSW 基于 005 examples，Playwright 验证真实路由。Content/query cache 设置短生命周期并禁用持久化。

回滚：隐藏 Console routes 不影响 API/数据；token/布局变化不得改变 API contract。
