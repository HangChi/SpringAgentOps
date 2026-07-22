# Feature Specification：Built-in Evaluators

- Feature ID：`009-built-in-evaluators`
- 状态：Implemented
- 日期：2026-07-21
- 依赖：008 Evaluation Runner

## 目的

提供可版本化、确定、可解释的内置 Evaluator，使同一输入和配置得到相同结果，并成为后续 Baseline/Quality Gate 的可信事实源。

## 需求

- **FR-EV-001** 提供 Exact Match、Contains、Regex Match、JSON Schema、Tool Called、Tool Sequence、Maximum Latency、Maximum Token Usage、Maximum Estimated Cost。
- **FR-EV-002** 每次返回 `PASS/FAIL/ERROR`、可选 score、稳定 reason code、安全 details 和 evaluator type/version/config digest。
- **FR-EV-003** Evaluator 必须纯函数式消费不可变 Case result，不修改 Run/Trace/Dataset。
- **FR-EV-004** Exact/Contains 明确 Unicode、大小写、空白和 JSON 结构化选项，默认不做隐式规范化。
- **FR-EV-005** Regex 使用有界、线性时间兼容引擎和 pattern/input 上限，非法 pattern 返回 ERROR。
- **FR-EV-006** JSON Schema 使用 Draft 2020-12；Schema 无效为 ERROR，instance 不匹配为 FAIL + bounded paths。
- **FR-EV-007** Tool evaluators 基于规范化 TOOL Span/name/order；缺失 Trace 数据为 ERROR，不假装 FAIL。
- **FR-EV-008** latency/token/cost evaluator 明确单位、包含边界和缺失值；超过阈值 FAIL，缺失测量 ERROR。
- **FR-EV-009** Suite 可逐个启停 Evaluator；执行顺序不得影响结果。
- **FR-EV-010** LLM-as-a-Judge 仅为未来插件，不内置、不默认、不影响确定结果。
- **NFR-EV-TEST-001** 每类 Evaluator 覆盖 pass/fail/error、边界、非法配置和确定性 property tests。
- **NFR-EV-SEC-001** details 不回显超限原始输出，Regex/Schema 不得造成资源耗尽。

## 验收

九类 evaluator golden fixtures 全部稳定；相同输入运行 100 次结果字节等价；Regex 恶意 pattern 被拒绝；JSON Schema invalid/instance fail 区分；missing token/cost 为 ERROR；tool order 选项可解释；禁用 evaluator 不执行且不改变其他结果。

非目标：模型裁判、脚本执行、用户上传 JVM code、聚合比较或 Gate 决策。
