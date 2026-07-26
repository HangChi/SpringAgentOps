# 运维手册

Quick Start 是单机开发配置，不是生产拓扑。生产必须提供 TLS、OIDC、独立 secret store、受控网络和
异地备份。

## 备份与恢复

一致性备份包含 MySQL、ContentStore、部署配置和密钥版本元数据。先暂停 Ingestion/worker，再使用组织
批准的 MySQL 物理备份或一致性逻辑快照，最后复制 ContentStore。每月至少在隔离环境恢复一次：迁移数据库、
校验随机 Trace 的内容引用、执行查询和一次确定性 Evaluation。只有演练成功的备份才能标记可恢复。

## 保留与容量

按 Project 配置 Trace、内容、审计和 GitHub Delivery 的保留期；删除任务使用租约并可恢复。容量预警至少
覆盖 MySQL 磁盘、ContentStore、Ingestion 队列、Evaluation backlog 和 Outbox。达到 70% 先扩容或缩短
已批准保留期，85% 限制非关键评测，禁止静默删除或绕过审计。

## 监控

监控 HTTP 状态码、Ingestion 接收/拒绝、队列丢弃原因、Outbox 重试、worker 租约恢复、MySQL 连接池、
磁盘和备份年龄。告警不得带 Project API Key、Prompt、工具参数或完整 Trace 内容。健康检查只证明进程和
依赖可用，不代替合成写入/查询探针。

## 密钥轮换

1. 创建新 Project API Key、Webhook secret、GitHub App private key 或数据库凭据。
2. 在 secret store 中并存新旧版本，先部署消费者。
3. 验证新版本流量和审计摘要。
4. 撤销旧版本，监控认证失败。
5. 记录轮换责任人、时间和受影响范围；日志中只写 key id。

本地 Compose 通过删除 `.env`、重新运行初始化脚本并重建容器轮换；数据库密码变化时需同时迁移用户密码，
不能直接用新 `.env` 打开旧 volume。

## 故障排查

| 症状 | 检查 | 恢复 |
| --- | --- | --- |
| 401 Ingestion | key id、撤销状态、容器环境 | 轮换并重启发送端，不记录原始 key |
| 403/404 Query | OIDC session、Project membership | 修正成员关系；不要关闭授权 |
| 429 Ingestion | Project quota、队列、retry-after | 尊重退避，扩容或调额 |
| Trace 无内容 | capture policy、脱敏结果 | 默认是正常；不要为调试绕过策略 |
| Evaluation 卡住 | lease、endpoint policy、预算 | 让租约恢复或安全取消 |
| Outbox 重试 | 下游状态、attempt、dead letter | 修复依赖后重放安全摘要 |

## 安全升级

高危漏洞先隔离受影响入口、撤销可能泄露凭据并保存无秘密证据，再升级到修复版本。不能及时升级时只采用
安全公告明确的缓解措施。完成后复核审计、进行入侵范围分析并按 [SECURITY](../../SECURITY.md) 协调披露。
