# GitHub App Foundation 数据模型

- `github_installation(host_name, installation_id, account_node_id, state_name,
  permissions_json, repository_selection, timestamps)`；
- `github_repository(host_name, repository_node_id, repository_id, installation_id,
  full_name, state_name, timestamps)`；
- `github_repository_binding(internal_id, repository_node_id, installation_id,
  project_id, state_name, version_number, timestamps)`；
- `github_webhook_delivery(delivery_id, event_name, action_name, payload_digest,
  matched_secret_version, status_name, received_at, expires_at)`；
- `github_webhook_inbox` 与 `github_outbox` 保存最小可信摘要、领取状态、租约、
  尝试次数和下一次执行时间；
- `github_audit_event` 保存项目绑定操作的安全摘要，不包含 secret、private key 或 token。

凭证不属于该数据模型：webhook secret 与 App private key 只通过可替换安全 port
读取，installation token 仅存在于有到期时间的内存 cache。外部 numeric/name 仅作属性，
node/installation/delivery ID 才是稳定 key；普通用户不能编辑 delivery。
