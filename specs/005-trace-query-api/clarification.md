# Trace Query API 澄清

- cursor 使用服务端签名 opaque token，包含 sort tuple、过滤摘要和 Project scope；默认 page size 50，最大 200。
- 时间范围必填或默认最近 24 小时，最大单次 30 天；更长范围需后续异步导出。
- 精确 external traceId 仍必须带 Project path/scope。
- 详情返回 flat spans + parent IDs，由服务端提供 deterministic order；不在 HTTP 嵌套无限树。
- 缺失 parent 标记 `ORPHAN`，循环/自引用存储不变量失败应返回安全诊断而非递归崩溃。
- Content 独立 endpoint 返回状态对象；空字符串/空数组/空对象返回 `CAPTURED_EMPTY` 且保留原始空值，不等于 `NOT_CAPTURED`。
- 内部 `STAGED` 不进入公开 Content 状态：按需读取返回 `503 CONTENT_UNAVAILABLE`；详情 availability 安全降级为 `EXPIRED`。
- Authorization 未确定 IdP，但 `ProjectAccessAuthorizer` 是硬依赖，默认拒绝；OQ-003 在真实入口上线前必须关闭。

## OQ-003 结论

005 只定义并调用授权 port：MySQL/HTTP 集成测试允许使用单一 authorizer fake；生产装配提供 `@ConditionalOnMissingBean` 的 deny-all 实现。真实 IdP/RBAC 接入仍属于 014，但在没有应用级 authorizer 时这些路由不可访问，因此不会以放行 stub 上线。
