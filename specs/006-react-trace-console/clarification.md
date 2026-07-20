# React Trace Console 澄清

- 列表默认最近 24 小时，50 条/页；用户应用过滤时替换 URL query，翻页 cursor 不写长期存储。
- 桌面布局为列表页；详情采用“树+瀑布主区 / inspector 侧栏”。窄屏先显示树和摘要，瀑布可横向检查，inspector 为全屏 drawer。
- 状态使用图标、文本和颜色三重编码；ERROR coral、OK cyan/neutral、UNSET slate。
- 1000 Span 使用虚拟化 flat tree，不递归渲染 DOM；循环数据以诊断行隔离。
- Content 点击后请求，离开详情即释放；默认不复制到剪贴板，显式复制给出敏感提示。
- 错误文案使用用户动作：“缩短时间范围”“重新加载”“检查 Project 权限”，不显示内部 code 之外的堆栈。
- 视觉动效只用于选择同步，150 ms 内并尊重 `prefers-reduced-motion`；不做持续环境动画。
