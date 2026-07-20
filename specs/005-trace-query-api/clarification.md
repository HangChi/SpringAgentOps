# Trace Query API 澄清

- cursor 使用服务端签名 opaque token，包含 sort tuple、过滤摘要和 Project scope；默认 page size 50，最大 200。
- 时间范围必填或默认最近 24 小时，最大单次 30 天；更长范围需后续异步导出。
- 精确 external traceId 仍必须带 Project path/scope。
- 详情返回 flat spans + parent IDs，由服务端提供 deterministic order；不在 HTTP 嵌套无限树。
- 缺失 parent 标记 `ORPHAN`，循环/自引用存储不变量失败应返回安全诊断而非递归崩溃。
- Content 独立 endpoint 返回状态对象；空字符串是 AVAILABLE 且 value 为空，不等于 NOT_CAPTURED。
- Authorization 未确定 IdP，但 `ProjectAccessAuthorizer` 是硬依赖，默认拒绝；OQ-003 在真实入口上线前必须关闭。
