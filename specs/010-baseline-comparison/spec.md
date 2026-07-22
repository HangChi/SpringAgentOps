# Feature Specification：Baseline Comparison

- Feature ID：`010-baseline-comparison`
- 状态：Implemented / Merge Ready
- 日期：2026-07-22
- 依赖：007、008、009

## 目标

把一个已完成的 Evaluation Run 设为命名 Baseline，并与使用相同 Dataset Version 的 Candidate Run 做可复现、逐 Case 可解释的差异比较。

## 需求

- **FR-BC-001** 用户可在 `Project + Evaluation Suite + channel` 范围将 `COMPLETED` Run 设为 Baseline；空 channel 默认 `main`。
- **FR-BC-002** Baseline pointer 使用 expected version 乐观并发，所有设置和替换写审计；历史 Run 与 Comparison 不变。
- **FR-BC-003** 仅允许相同 Dataset Version 的 Run 比较，否则返回 `DATASET_VERSION_MISMATCH`，且不创建结果。
- **FR-BC-004** 输出成功率、平均评分、平均成本、平均延迟、P95 延迟、Tool error rate 的 baseline、candidate、绝对及相对差值。
- **FR-BC-005** 按稳定 Test Case ID 输出新增失败、已修复、仍失败、仍通过及不可比较集合。
- **FR-BC-006** ERROR、CANCELLED、缺失 measurement 的分母和可用性必须显式表达；缺失值不得伪装成 0。
- **FR-BC-007** Comparison 保存输入 Run IDs、算法版本、不可变结果摘要，并支持幂等创建。
- **FR-BC-008** 服务端验证 Project、Suite、channel 和 Run 范围一致性。
- **NFR-BC-PERF-001** 10,000 Case 比较必须在受控资源内确定性完成。
- **NFR-BC-TEST-001** 指标 golden fixtures、边界规则、分类分区、持久化及 API 行为采用纵向 TDD。

## 计算规则

- 成功率分母仅含 `PASSED + FAILED`；`ERROR/CANCELLED` 单独计入 coverage。
- 评分分母为所有非空、有限 evaluator score；延迟、成本和 Tool error 分别使用自身可测样本数。
- P95 使用 nearest-rank：对升序样本取 `ceil(0.95 × n)`。
- 绝对差值为 `candidate - baseline`；baseline 为 0 时相对差值为 `null`，原因是 `BASELINE_ZERO`。
- 任一侧缺测时差值为 `null`，原因是 `MEASUREMENT_MISSING`；成本币种不一致时为 `CURRENCY_MISMATCH`。
- Case 五个集合互斥，其并集等于两次 Run 的 Case ID 并集。

## 非目标

Quality Gate 判定、统计显著性、跨 Dataset 智能匹配和自动选择 Baseline 不在本特性范围内。
