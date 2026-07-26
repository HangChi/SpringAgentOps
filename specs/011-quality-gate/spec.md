# Feature Specification：Quality Gate

- Feature ID：`011-quality-gate`
- 状态：Implemented / Merge Ready
- 日期：2026-07-26
- 依赖：010、009、Project authorization/audit

## 目的

把版本化规则确定地应用于 Baseline Comparison，给出可解释的 PASSED、FAILED 或 NOT_EVALUATED 结论，供人工发布和 GitHub Check 使用。

## 需求

- **FR-QG-001** Project 可创建、查看、修改、启停和版本化 Quality Gate。
- **FR-QG-002** 支持成功率最大下降、最低平均评分、费用最大增长、P95 延迟最大增长、安全 evaluator 零失败、核心 Case 必须通过。
- **FR-QG-003** Gate evaluation 固定使用一个 immutable gate version 与 comparison digest，重复执行结果相同。
- **FR-QG-004** 结果为 `PASSED/FAILED/NOT_EVALUATED`，并包含每条规则的 status、threshold、actual、reason code。
- **FR-QG-005** 任一规则明确违反则 FAILED；输入不可用、coverage 不足或 comparison 不兼容按规则策略产生 NOT_EVALUATED，不得伪装 PASSED。
- **FR-QG-006** 安全规则和核心 Case 缺失结果默认 fail closed 为 NOT_EVALUATED/FAILED（由规则显式 policy，默认 NOT_EVALUATED）。
- **FR-QG-007** 规则顺序不影响总体结论；所有规则都执行并返回，不短路隐藏更多失败。
- **FR-QG-008** 配置与启停写审计；历史 evaluation 保留原 gate version，不随修改变化。
- **FR-QG-009** Project scope 强制一致，不能把其他 Project comparison 用于 Gate。
- **NFR-QG-TEST-001** 规则 truth table、边界、missing、组合和确定性 property tests 按 TDD 实现。

## 验收

六类规则 pass/fail 边界正确；missing metric 不误判 passed；多个失败全部列出；相同输入结果 digest 相同；规则重排不改变结论；修改 Gate 生成新版本且旧结果不变；跨 Project 拒绝；禁用 Gate 返回 NOT_EVALUATED + reason。

非目标：自动合并 PR、GitHub API 发布、统计显著性、任意表达式/脚本规则。
