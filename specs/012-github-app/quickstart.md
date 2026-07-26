# GitHub App Foundation Quick Start

## 1. 注册 App

以 [`github-app-manifest.yaml`](contracts/github-app-manifest.yaml) 为唯一权限与事件清单：
Metadata read、Pull requests read、Checks write；不要增加 Contents、Administration、
Issues 或 Actions 权限。Webhook URL 是 `/api/v1/github/webhooks`。

宿主应用必须提供两个安全实现：

- `GitHubWebhookSecretProvider`：从加密 secret store 返回 active secret，并可选返回有
  `acceptUntil` 的 previous secret；
- `GitHubPrivateKeyProvider`：返回 App ID、key version 和 RSA private key。

凭证不得写入 application 配置、数据库、fixture、日志或审计。

## 2. 验证 webhook

以下 PowerShell 示例只使用本地开发 canary。`$body` 必须与发送的 UTF-8 bytes 完全一致：

```powershell
$body = Get-Content specs/012-github-app/contracts/fixtures/installation-created.json -Raw
$secret = [Text.Encoding]::UTF8.GetBytes("local-canary-webhook-secret-32-bytes")
$hmac = [Security.Cryptography.HMACSHA256]::new($secret)
$signature = "sha256=" + [Convert]::ToHexString(
  $hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes($body))).ToLowerInvariant()

Invoke-RestMethod -Method Post `
  -Uri http://localhost:8080/api/v1/github/webhooks `
  -ContentType application/json `
  -Headers @{
    "X-GitHub-Delivery" = "quickstart-delivery-1"
    "X-GitHub-Event" = "installation"
    "X-Hub-Signature-256" = $signature
  } `
  -Body $body
```

首次返回 `202/ACCEPTED`；使用相同 delivery ID 重放返回 `200/DUPLICATE`，不会产生第二条
inbox/outbox 事件。签名错误返回 `401` 且零写入。

## 3. 绑定仓库

installation/repository webhook 同步完成后，由宿主提供的 project authorizer 放行维护者：

```http
PUT /api/v1/projects/project-alpha/github/repositories/R_repo
Content-Type: application/json

{"installationId":991}
```

一个 GitHub repository node ID 只能绑定一个 Project。解绑请求携带当前版本：

```http
DELETE /api/v1/projects/project-alpha/github/repositories/R_repo
If-Match: 1
```

`installation.suspend/deleted` 或 `installation_repositories.removed` 会立即停用相关绑定；
此后 token scope 查询失败。

## 4. 验证

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress test
```

验证覆盖 HMAC 官方向量、secret rotation、并发 Delivery、MySQL 原子 inbox/outbox、
worker crash/retry、仓库移除、跨 Project 隔离、RS256 App JWT、repository-scoped token、
GitHub API WireMock 和机器契约生成。
