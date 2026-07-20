# Feature Specification：React Trace Console

- Feature ID：`006-react-trace-console`
- 状态：Draft
- 创建日期：2026-07-21
- 依赖：005 Trace Query API、Project authorization

## 目的

让 Spring AI 开发者快速回答“哪一步失败、耗时在哪里、调用了什么模型/工具、内容为何不可见”。页面的单一工作是从 Trace 列表进入一次执行，并在同一时间坐标中理解 Span 层级与延迟。

## 需求

- **FR-TC-001** Trace 列表支持时间范围、状态、Environment、Service、Agent、模型、Tool、最低耗时和 Trace ID 过滤，并把过滤状态编码到 URL。
- **FR-TC-002** 列表展示开始时间、Service、Agent、状态、耗时、输入/输出 Token 与费用，支持 cursor 加载、空/错/加载状态。
- **FR-TC-003** 详情必须同步展示 Span 执行树与共享时间轴瀑布图；选择任一侧在另一侧保持选中与可见。
- **FR-TC-004** Span inspector 展示类型、名称、模型/工具、时间、状态、Attributes、输入、输出和错误。
- **FR-TC-005** NOT_CAPTURED 必须显示“未采集”，空内容显示“已采集，内容为空”，过期/删除显示对应原因。
- **FR-TC-006** Content 仅在用户展开对应 slot 时按需请求；列表与初始详情不得预取大型内容。
- **FR-TC-007** orphan/迟到 Span、深树和大量 Span 必须可理解且不导致无限递归或页面冻结。
- **FR-TC-008** 过滤、选择、展开和错误恢复全部可键盘操作，并提供屏幕阅读器名称、焦点与 reduced-motion。
- **FR-TC-009** 页面不得把 Project API Key、Content 或错误堆栈写入 localStorage、analytics 或普通日志。
- **NFR-TC-PERF-001** 1000 Span 详情交互目标保持 60fps；长列表/树使用虚拟化，Content 不计入初始 bundle/data。
- **NFR-TC-TEST-001** 组件行为、API contract、a11y 和关键 Playwright 流程按纵向 TDD 实现。

## 设计方向

主题是“执行信号台”，不是通用 SaaS dashboard。签名元素是树节点与瀑布条共享的一条可追踪时间脊线：选择 Span 时只突出其 ancestor path 与时间区间，其余信息退后但不消失。

颜色：`Signal Navy #122033`、`Slate #33465F`、`Cloud #F4F7FA`、`Pulse Cyan #2B8CBE`、`Fault Coral #D85C5C`、`Cost Amber #C48A21`。字体：Instrument Sans 用于界面，IBM Plex Mono 用于 ID、时间和属性。颜色不作为唯一状态编码。

## 验收

过滤 URL 可分享/恢复；空列表指导检查时间或接入；详情树/瀑布同步；键盘选择与焦点正确；NOT_CAPTURED/empty/expired 明确；1000 Span 可用；Content 按需且不会进入浏览器持久存储；API 401/404/429/5xx 给出具体恢复动作。

非目标：编辑 Trace、修改采集策略、Evaluation UI、移动端完整瀑布编辑、3D/装饰动画。完成需视觉/a11y/API contract/性能与四 Gate。
