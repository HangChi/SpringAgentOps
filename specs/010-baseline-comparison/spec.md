# Feature Specification：Baseline Comparison

- Feature ID：`010-baseline-comparison`
- 状态：Draft
- 日期：2026-07-21
- 依赖：008、009、007

## 目的

把一个已完成 Evaluation Run 作为命名 Baseline，并与相同 Dataset Version 的 Candidate 做可复现、逐 Case 可解释的差异比较。

## 需求

- **FR-BC-001** Project 用户可以在 Evaluation Suite + channel 范围把 COMPLETED Run 标记为 Baseline。
- **FR-BC-002** Baseline pointer 变更使用乐观并发并写审计；历史 Run/Comparison 不修改。
- **FR-BC-003** 只允许相同 Dataset Version 比较，否则返回明确 `DATASET_VERSION_MISMATCH`。
- **FR-BC-004** 返回成功率、平均评分、平均费用、平均/P95 延迟、Tool error 的 baseline/candidate/absolute/relative delta。
- **FR-BC-005** 按稳定 Test Case ID 返回新增失败、已修复、仍失败、仍通过与不可比较集合。
- **FR-BC-006** ERROR/CANCELLED/missing measurement 的分母和 delta 规则必须显式，不能被默认为 0。
- **FR-BC-007** Comparison 保存输入 Run IDs、metric algorithm version 和 immutable result digest，重复请求幂等。
- **FR-BC-008** Project scope 与 Dataset/Suite/channel 一致性必须服务端验证。
- **NFR-BC-PERF-001** 10,000 Case 比较在受控资源内完成；必要时异步，但结果确定。
- **NFR-BC-TEST-001** metric golden fixtures、边界/property tests 和 API 行为采用纵向 TDD。

## 验收

设置/替换 baseline 可审计；同版本 candidate 得到稳定 delta；不同版本拒绝；0 baseline metric 不产生无穷百分比而标记 undefined；missing/error 不伪装 0；Case 分类完整互斥；并发 baseline 更新检测冲突；相同比较返回同一结果。

非目标：Quality Gate 判定、统计显著性、跨 Dataset 智能匹配、自动选择 Baseline。
