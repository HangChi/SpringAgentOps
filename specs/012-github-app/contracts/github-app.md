# GitHub App Contract

Webhook required headers：`X-Hub-Signature-256`、`X-GitHub-Delivery`、`X-GitHub-Event`、JSON Content-Type。订阅：installation、installation_repositories、pull_request，以及 013 rerun 所需 check_run。

Permission manifest：Metadata read（implicit）、Pull requests read、Checks write；无 Contents、Administration、Issues、Actions write。

内部事件只包含 deliveryId、event/action、installationId、repository node ID、PR number/head/base SHA（适用时）和 sender ID；不保存完整不受信任 payload 作为普通日志。
