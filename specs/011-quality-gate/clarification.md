# Quality Gate 澄清

- Gate 在 Project 内有 name 与单调 version；ACTIVE 指向一个 immutable version。
- 百分比规则使用 010 relative delta；baseline=0/metric unavailable 默认 NOT_EVALUATED。
- 所有阈值包含边界：实际值等于阈值时通过。
- success/cost/latency 规则可配置最小 sample/coverage；不足时 NOT_EVALUATED。
- security evaluator 通过 evaluator type/tag 选择，任何匹配 FAIL 则 Gate FAILED，ERROR/missing 默认 NOT_EVALUATED。
- 核心 Case 以 Dataset Version caseId 引用；Case FAIL 为 FAILED，ERROR/missing 为 NOT_EVALUATED。
- 总体优先级：任一 FAILED → FAILED；否则任一 NOT_EVALUATED → NOT_EVALUATED；否则 PASSED。
