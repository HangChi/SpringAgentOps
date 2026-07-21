# GitHub App Foundation 技术计划

`github` 模块包含 webhook adapter、Installation/RepositoryBinding aggregates、DeliveryInbox、credential/token ports。入口顺序：body limit → required headers → HMAC raw bytes → delivery reserve → event schema → inbox/outbox transaction → 2xx。

私钥/secret 通过 encrypted secret store port；installation token client 使用 GitHub API version header、超时、无 redirect 和安全日志。跨模块只发布 `GitHubEventAccepted` 摘要，013 消费。

TDD：invalid signature → valid installation → duplicate delivery → repository add/remove → binding/audit → secret rotation → token lifecycle → oversize/unknown event → crash recovery。回滚停用 webhook/App binding，保留 delivery audit 到期清理。

官方依据：[GitHub App permissions](https://docs.github.com/en/apps/creating-github-apps/registering-a-github-app/choosing-permissions-for-a-github-app)、[Webhook events](https://docs.github.com/en/webhooks/webhook-events-and-payloads)。
