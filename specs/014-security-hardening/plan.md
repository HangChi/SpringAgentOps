# Security Hardening 技术计划

identity/project/policy/audit 模块各自拥有 repository；Spring Security 组合 OIDC/session 与 API Key filter。授权策略集中为 application service/method rules，所有 repository signatures 包含 Project scope，ArchUnit/Modulith 验证边界。

API Key：CSPRNG → show once → prefix+hash+encrypted pepper reference → authenticate → project principal；rotation 先创建新 key、重叠窗口后吊销旧 key。Policy version 在 ingestion transaction 前解析并执行。Audit 由稳定 port 追加，业务事务失败不产生成功审计。

测试顺序：anonymous deny → role matrix → Project CRUD → key lifecycle → content policy → audit immutability → cross-project generated suite → browser security → retention → secret canary → supply-chain gates → threat evidence matrix。

回滚不得关闭授权/脱敏；功能回滚通过禁用新入口、恢复前一 policy/version。数据库安全迁移只向前修复。
