# Trace Ingestion 澄清记录

- 状态：Proposed
- 日期：2026-07-21

- **Q1 两级校验如何保持部分成功？** 先以流式边界验证可安全读取的外壳；外壳合法后逐 item 校验，框架不得因一个数组元素无效自动拒绝整批。
- **Q2 幂等何时占位？** 认证与安全读取后、任何 item 写入前，以 Project+Key 原子占位；绑定规范未压缩 payload digest 和最终响应。
- **Q3 207 是否重试？** 服务端把它作为终态；客户端只能修正拒绝 item 后用新 Key 发送新 payload。
- **Q4 脱敏失败怎么办？** 对应 Content 降级/拒绝采用 Project 策略；绝不以原文继续。策略引擎不可用时返回 503 且不写入。
- **Q5 此 Feature 如何在没有 004 时测试？** 使用内存原子 `TraceWritePort` fake 验证边界；生产发布需与 004 组合。
- **Q6 是否发布领域事件？** 只在 write port 成功后通过稳定应用端口发布 `TraceAccepted` 摘要；可靠 outbox 实现属于 004/后续 Worker。
- **Q7 规范 digest？** JSON 解析、Schema 校验、UTC 时间与属性排序规范化后计算；算法版本写入存储端口契约，不暴露到 HTTP。

批准前需接受 ADR-0001，并确认 Project key/auth 与 policy 端口的临时 fake 不代表完整 Project Feature。
