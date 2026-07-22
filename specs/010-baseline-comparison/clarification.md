# Baseline Comparison Clarifications

- Baseline 唯一范围采用 `Project + Suite + channel`；channel 是最长 63 字符的小写 slug，默认 `main`。
- `COMPLETED` Run 才能成为 Baseline 或 Candidate；Case 可以包含 `ERROR/CANCELLED`。
- 相对差值方向统一为 `(candidate - baseline) / baseline`。
- `ERROR/CANCELLED` 不进入成功率分母；所有缺失 measurement 保持 `null`。
- 成本只在两侧所有已测样本均有且使用同一币种时可比较。
- Tool error rate 的分母是具有 `toolErrorCount` measurement 的 Case；大于 0 视为该 Case 有 Tool error。
- P95 采用 nearest-rank，不插值。
- OQ-011 已按上述 scope 决议关闭；Quality Gate 属于后续特性。
