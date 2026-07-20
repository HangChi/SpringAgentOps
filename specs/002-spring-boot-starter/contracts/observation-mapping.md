# Spring AI Observation 映射契约

- Feature：`002-spring-boot-starter`
- 目标：Spring AI stable observation → 001 v1.0.0

| Source observation | 001 type | Required mapping |
|---|---|---|
| ChatModel completion | MODEL | trace/span IDs、start/end、status、`gen_ai.operation.name`、`gen_ai.request.model` |
| Tool Calling completion | TOOL | IDs、parent、start/end、status、`execute_tool`、`gen_ai.tool.name` |
| outer ChatClient context（可用时） | AGENT | root context/name/status；不要求内容 |

## 白名单元数据

- provider/model/response model；
- input/output/reasoning token count；
- tool name/call id；
- error type；
- Spring AI semantic convention version（可获得时）。

Prompt、completion、tool arguments 和 result 永远映射为 001 `Content`，不得写入 `attributes`。内容关闭时状态为 `NOT_CAPTURED`；开启且脱敏成功后为 `CAPTURED`。

## 状态规则

- 正常结束：`OK`；
- source 未设置且无异常：`UNSET`；
- Observation error：`ERROR` + error type；
- error message 只有通过内容采集与脱敏边界后才可进入受限字段；默认省略；
- 只发送已结束 Span，`endedAt` 必填。

## 兼容规则

adapter 只使用 Spring AI 公开 Observation/Context API。patch 版本缺少可选元数据时省略字段，不得反射私有字段。source 属性新增不会自动导出，必须先更新本白名单、001 mapping 和测试。
