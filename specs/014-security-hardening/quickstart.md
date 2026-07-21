# Security Hardening Quick Start（规格预览）

以本地一次性 bootstrap token 创建 OWNER，建立 Project/Environment/API Key，保存 key 后确认无法再次读取。用 VIEWER 尝试 key 创建应拒绝；吊销 key 后 ingestion 401；运行 secret canary 和跨 Project 测试，最后检查追加式审计。
