# Trace Console UI Contract

| Surface | Required states |
|---|---|
| Trace list | loading, empty-unfiltered, empty-filtered, results, recoverable error, unauthorized |
| Trace detail | loading, not found/not authorized, partial/orphan, results, retryable error |
| Content slot | NOT_CAPTURED, AVAILABLE_LOADING, AVAILABLE_EMPTY, AVAILABLE_VALUE, EXPIRED, DELETED, ERROR |
| Span row | OK, ERROR, UNSET, selected, ancestor, orphan, keyboard focus |

URL contract: `/projects/:projectId/traces` + documented query filters；`/projects/:projectId/traces/:traceId#span=:spanId`。界面词汇只使用用户概念，不显示 repository、DTO 或 storage reference。
