# GitHub App Contract

Webhook required headers：`X-Hub-Signature-256`、`X-GitHub-Delivery`、`X-GitHub-Event`、JSON Content-Type。订阅：installation、installation_repositories、pull_request，以及 013 rerun 所需 check_run。

Permission manifest：Metadata read（implicit）、Pull requests read、Checks write；无 Contents、Administration、Issues、Actions write。

内部事件只包含 deliveryId、event/action、installationId、repository node ID、PR number/head/base SHA（适用时）和 sender ID；不保存完整不受信任 payload 作为普通日志。

机器契约：

- [`github-app-manifest.yaml`](github-app-manifest.yaml)：权限、订阅事件、批准 action 与 API version；
- [`github-app.openapi.yaml`](github-app.openapi.yaml)：Webhook 与 Project repository binding API；
- [`github-event-accepted.schema.json`](github-event-accepted.schema.json)：跨模块最小可信事件；
- [`fixtures/`](fixtures/)：installation、repository selection、pull request 与 check run 官方形状 fixture。

Webhook 成功语义：首次可信事件返回 `202`，重复 delivery 返回 `200`，未知但合法
event/action 返回 `202/IGNORED`；所有响应禁止回显 payload 或凭证。
