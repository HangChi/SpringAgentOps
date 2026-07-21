# Baseline Comparison 澄清

- Baseline 唯一范围为 `(projectId, suiteId, channel)`；channel 默认 `main`，匹配小写 slug。
- 只有 COMPLETED Run 可成为 Baseline；包含 Case ERROR 仍可，但 comparison 明确 coverage/error rate。
- success rate 分母为可评价 enabled cases；ERROR/CANCELLED 单列，不自动算 FAIL，coverage 同时展示。
- 平均/分位数只使用存在的同单位 measurement，并返回 sample count；费用 currency 不同则该 metric 不可比较。
- relative delta 的 baseline=0 时返回 null + `BASELINE_ZERO`，absolute delta 仍可用。
- P95 使用固定 nearest-rank 算法并记录 algorithm version。
- Case identity 使用 Dataset Version 内稳定 caseId；集合必须互斥且总和等于 union。
