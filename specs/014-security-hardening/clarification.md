# Security Hardening 澄清

- OQ-003：生产采用外部 OIDC，不存用户密码；首次管理员由配置的 OIDC subject/email allowlist bootstrap，使用后记录审计并可移除配置。本地开发使用一次性 bootstrap token。
- OQ-004：MVP 仅展示 Project；内部每个部署有 default Organization，为未来多组织保留边界。
- OWNER 管理 Project/roles/keys/integrations；MAINTAINER 管理数据、suite/gate/policy；DEVELOPER 运行/查看；VIEWER 只读。精确矩阵写 contract。
- API Key 原始值只在创建 response 出现一次；hash 使用专用慢哈希/pepper 方案，lookup 通过公开前缀定位后恒定时间验证。
- session 不进入 localStorage；Project API Key 永不发送到浏览器长期存储。
- 审计保存摘要/digest 而非完整敏感前后值；普通应用路径无 update/delete port。
- 高危漏洞若暂不能修复，必须有时限、owner、影响、补偿控制和 Accepted risk record；不能静默 allowlist。
