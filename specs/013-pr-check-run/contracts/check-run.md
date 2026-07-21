# Pull Request Check Contract

Conclusion mapping：PASSED=`success`；FAILED=`failure`；NOT_EVALUATED=`neutral`；execution error=`neutral`（可由未来显式 policy 设 failure）；cancel=`cancelled`；timeout=`timed_out`。

Output 包含 title、summary、details_url；summary 只含版本/指标/规则/Case 的脱敏摘要。external_id 编码内部 execution ID，不含 secret。

订阅 payload 只使用 012 规范摘要；GitHub API 使用 versioned Accept/API headers 与 installation token。
