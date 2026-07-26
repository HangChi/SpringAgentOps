# Pull Request Check Contract

Conclusion mapping：PASSED=`success`；FAILED=`failure`；NOT_EVALUATED=`neutral`；execution error=`neutral`（可由未来显式 policy 设 failure）；cancel=`cancelled`；timeout=`timed_out`。

Output 包含 title、summary、details_url；summary 只含版本/指标/规则/Case 的脱敏摘要。external_id 编码内部 execution ID，不含 secret。

订阅 payload 只使用 012 规范摘要；GitHub API 使用 versioned Accept/API headers 与 installation token。

Trigger contract：opened/reopened/synchronize/ready_for_review 可触发；draft/closed
不创建新运行。base branch 匹配后应用 repository-relative POSIX path；exclude 优先，
include 为空表示全部，否则至少命中一项。changed-files 不完整或 API 不可用时发布
neutral `TRIGGER_NOT_EVALUATED`。

Permission contract：只申请 `metadata:read`、`pull_requests:read`、`checks:write`。
fork 与非 fork 均只评估配置好的安全 Agent endpoint；不 checkout PR，不执行 PR 代码，
不向 candidate-controlled 输入传递 SpringAgentOps 或 GitHub secret。

Idempotency contract：普通运行键为 repository+PR+head SHA+suite+config version+attempt 1；
rerequest 递增 attempt 并保留 suite/baseline/Gate version snapshot。Check create 先按
name/head/external_id 收敛，Evaluation/Comparison 使用 execution-derived idempotency key。
