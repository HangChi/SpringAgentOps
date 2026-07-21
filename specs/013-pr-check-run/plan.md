# Pull Request Check Run 技术计划

`github` 模块消费 012 accepted events，通过 TriggerPolicy、GitHubPullRequestClient、EvaluationCommandPort、CheckRunClient 编排。Persistent orchestration state 记录 head/config/attempt、GitHub check ID、evaluation ID、lease 与 last published state。

流程：event dedupe → binding/config → fetch files → match → reserve orchestration → create queued Check → create Run → update in_progress → comparison/gate → completed conclusion。每一步可重入，外部 calls 以 stored IDs 收敛。

TDD：path skip → happy success → gate failure → not evaluated/error → duplicate → new SHA supersede → rate limit/recovery → rerequest → fork secrets → bounded summary。使用 GitHub API stub 和真实 orchestration DB。

官方 Checks 要求 Checks write 且只有 GitHub App 可创建 Check Run：[GitHub Checks API](https://docs.github.com/en/rest/guides/using-the-rest-api-to-interact-with-checks)。
