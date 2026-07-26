# GitHub App Foundation 技术计划

`github` 模块包含 webhook adapter、Installation/RepositoryBinding aggregates、DeliveryInbox、credential/token ports。入口顺序：body limit → required headers → HMAC raw bytes → delivery reserve → event schema → inbox/outbox transaction → 2xx。

私钥/secret 通过 encrypted secret store port；installation token client 使用 GitHub API version header、超时、无 redirect 和安全日志。跨模块只发布 `GitHubEventAccepted` 摘要，013 消费。

TDD：invalid signature → valid installation → duplicate delivery → repository add/remove → binding/audit → secret rotation → token lifecycle → oversize/unknown event → crash recovery。回滚停用 webhook/App binding，保留 delivery audit 到期清理。

## 已实施决策

- `io.springagentops.github` 是独立 feature package；对外仅暴露可信摘要、仓库绑定和
  installation token ports。
- HTTP adapter 有界读取 raw bytes；验签前不反序列化，验签后才执行 event/action 与字段校验。
- `github_webhook_delivery`、inbox、outbox 和 installation/repository 状态在同一
  InnoDB 事务提交；worker 使用租约与幂等 delivery key。
- GitHub App JWT 使用外部私钥 port 和 RS256；installation token 仅按
  installation/repository/permission scope 缓存于进程内，到期前刷新。
- webhook secret 支持 active/previous 双版本窗口，数据库只记录命中的 key version。

官方依据：[GitHub App permissions](https://docs.github.com/en/apps/creating-github-apps/registering-a-github-app/choosing-permissions-for-a-github-app)、[Webhook events](https://docs.github.com/en/webhooks/webhook-events-and-payloads)。
