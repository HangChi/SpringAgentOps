# Pull Request Check Quick Start

## 配置

1. 完成 012 GitHub App 安装与 repository binding；App 权限保持
   `metadata:read`、`pull_requests:read`、`checks:write`。
2. 创建并激活 Evaluation Suite、Baseline channel 与 Quality Gate。
3. 通过 `PrCheckStore.saveConfiguration` 保存 repository 对应的
   `PrCheckConfiguration`，固定 suite、baseline channel、Gate version、base branch
   与 include/exclude path。
4. 生产环境配置 `springagentops.github.pr-check-details-base`；GitHub API 默认使用
   `https://api.github.com`，本地 provider stub 可把
   `springagentops.github.pr-check-api-base` 指向 loopback HTTP。

## 验证

```powershell
mvn -pl backend -Dtest=PrCheckVerticalIntegrationTest test
```

该纵向测试使用 GitHub API stub 与真实 MySQL orchestration DB，发送 012
`GitHubEventAccepted` synchronize event，覆盖 path filter、queued/in_progress Check、
Evaluation→Comparison→固定 Gate version、success 发布与 delivery/execution 去重。

额外场景由 `PrCheckOrchestratorTest` 覆盖：new SHA supersede、rerequest attempt、
Gate failure/neutral/execution error/timeout、fork secret boundary、重试恢复和 summary
安全截断。
