# Feature Specification：Pull Request Check Run

- Feature ID：`013-pr-check-run`
- 状态：Implemented
- 日期：2026-07-21
- 依赖：012、008、010、011、ADR-0004

## 目的

把可信 PR 事件按 branch/path 规则转换为一次幂等 Evaluation Run，并持续更新 GitHub Check Run，清楚区分质量回归、未评估和执行故障。

## 需求

- **FR-PR-001** 处理 pull_request opened/reopened/synchronize/ready_for_review 与 check_run rerequested；draft 默认不触发。
- **FR-PR-002** Project 可配置 base branch、include/exclude path、Suite、Baseline channel 和启停。
- **FR-PR-003** changed files 通过 GitHub Pull requests API 分页获取并以确定规则匹配；API 不完整时不得猜测触发结果。
- **FR-PR-004** 以 repository+PR+head SHA+suite/config version 幂等创建 Evaluation/Check；重复 Delivery 不重复运行。
- **FR-PR-005** 新 head SHA 到达时旧 Check 标记 superseded/cancelled，并请求取消旧 Evaluation，不把旧结果发布到新 SHA。
- **FR-PR-006** Check lifecycle 映射 queued→in_progress→completed，并展示 baseline、candidate、成功率/费用/延迟变化、Gate、主要失败 Case 和报告链接。
- **FR-PR-007** Gate PASSED→success，FAILED→failure，NOT_EVALUATED→neutral；Evaluation 基础设施错误默认 neutral 并明确 `EXECUTION_ERROR`，不得称为质量回归。
- **FR-PR-008** GitHub API 429/5xx/secondary rate limit 使用有界重试和幂等 update；token/响应 body 不进入日志。
- **FR-PR-009** fork PR 不获得 SpringAgentOps/GitHub secrets，不 checkout 或执行不受信任 PR 代码；只使用已配置的安全 Agent endpoint。
- **FR-PR-010** 手动 rerequest 生成新 attempt，保留同一 head SHA 关联与审计，不覆盖历史 Evaluation。
- **NFR-PR-REL-001** worker crash 后恢复 Check/Evaluation 状态，不产生多个 active Check。
- **NFR-PR-TEST-001** webhook→filter→run→comparison→gate→check 使用 provider stub 的纵向 TDD/E2E。

## 验收

匹配路径触发、不匹配跳过；重复 synchronize 只一个 active run；新 SHA supersede 旧值；Gate 三状态映射正确；runner error neutral 且文案不误报；rerequest 新 attempt；fork 不获 secrets；GitHub rate limit 后恢复；summary 超长被安全截断并链接完整报告。

非目标：checkout/构建 PR、GitHub Actions workflow、自动合并、代码 annotations、部署 candidate endpoint。
