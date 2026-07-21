# Security Hardening 数据模型

`UserIdentity(issuer,subject,display,active)`；`Organization`（MVP default）；`Project(id,orgId,state)`；`ProjectMembership(projectId,userId,role)`；`Environment`；`ApiKey(id,prefix,hash,createdAt,expiresAt?,revokedAt?,lastUsedAt?)`；`CapturePolicyVersion`；`AuditRecord`；`RetentionPolicy/Run`；`AcceptedRisk(expiresAt,owner,controls)`。

角色与状态转换只通过授权 application service。ApiKey raw value、OIDC token、GitHub private key/webhook secret 永不进入普通实体字段或审计。
