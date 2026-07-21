# GitHub App Foundation 数据模型

- `GitHubInstallation(host,installationId,account,state,permissions,repositorySelection)`；
- `RepositoryBinding(repositoryNodeId,installationId,projectId,state,version)`；
- `WebhookDelivery(deliveryId,event,action,payloadDigest,status,receivedAt,expiresAt)`；
- `WebhookInbox(deliveryId,minimalPayload,outboxState,attempt)`；
- `CredentialReference(type,keyVersion,encryptedRef)`。

外部 numeric/name 仅作属性，node/installation/delivery ID 才是稳定 key。状态 ACTIVE/SUSPENDED/REMOVED 单向约束；普通用户不能编辑 delivery。
