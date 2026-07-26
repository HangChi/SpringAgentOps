# Authorization Matrix

服务端使用下列固定矩阵。未列出的动作一律拒绝；Project 已归档时，除
`PROJECT_READ`、`AUDIT_READ` 和历史数据读取外一律拒绝。

| Permission | OWNER | MAINTAINER | DEVELOPER | VIEWER |
|---|:---:|:---:|:---:|:---:|
| PROJECT_READ | ✓ | ✓ | ✓ | ✓ |
| PROJECT_UPDATE / PROJECT_ARCHIVE | ✓ |  |  |  |
| MEMBERSHIP_MANAGE | ✓ |  |  |  |
| API_KEY_MANAGE | ✓ |  |  |  |
| INTEGRATION_MANAGE | ✓ |  |  |  |
| ENVIRONMENT_READ | ✓ | ✓ | ✓ | ✓ |
| ENVIRONMENT_MANAGE | ✓ | ✓ |  |  |
| POLICY_READ | ✓ | ✓ | ✓ | ✓ |
| POLICY_MANAGE | ✓ | ✓ |  |  |
| DATA_READ / RUN_READ | ✓ | ✓ | ✓ | ✓ |
| DATA_MANAGE / RUN_EXECUTE | ✓ | ✓ | ✓ |  |
| AUDIT_READ | ✓ | ✓ |  |  |
| RETENTION_MANAGE | ✓ |  |  |  |

## 身份入口

- 生产环境只接受外部 OIDC Authorization Code + PKCE，服务端保存 session。
- OIDC bootstrap allowlist 只用于首次 OWNER 建立，成功后写审计并可删除配置。
- 本地开发的 bootstrap token 必须显式配置、单次使用、使用后只保存摘要。
- 浏览器不得接收或持久化 Project API Key；machine ingestion key 只具备 ingestion scope。

## Organization 与 Project

每个部署创建一个不可删除的 default Organization。所有业务实体、repository
方法和授权判断都必须携带 `projectId`；对不存在和无权限的 Project 返回相同的
稳定拒绝结果，避免 IDOR 枚举。

## 密钥与风险

- API Key 使用 CSPRNG，原值仅在创建响应中出现一次；数据库仅保存公开前缀、
  随机 salt、慢哈希、pepper 引用和生命周期元数据。
- pepper、OIDC token、GitHub private key/webhook secret 由 secret store 提供，
  不进入普通实体、审计、日志、指标、trace、错误或前端存储。
- 高危发现默认阻止发布。例外必须记录 owner、到期时间、影响、补偿控制和证据；
  过期记录不再有效。
- 运行时数据库账号对 `security_audit_record` 只授予 `INSERT`/`SELECT`；应用只暴露
  append port。迁移账号与运行时账号必须分离，普通应用路径不得持有 UPDATE/DELETE。
