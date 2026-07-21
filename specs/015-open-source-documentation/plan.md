# Open-source Documentation 技术计划

信息架构：README（激活）→ `docs/getting-started` → concepts → guides → reference → operations → contributing → security → releases。每个 Feature quickstart 汇入端到端路径但保留本地事实源链接。

Compose 包含 app、MySQL 8.0+ 和必要的本地 ContentStore；mock agent/example 独立 profile，Ollama optional profile。健康检查决定顺序，不使用固定 sleep。初始化生成一次性本地 key 并明确输出/存储边界。

Docs CI：Markdown links/anchors/lint、code block extraction、Compose config、clean-room Quick Start、OpenAPI/JSON Schema examples、secret scan、container vulnerability/SBOM、release dry-run。命令固定版本或通过 wrapper。

TDD：README first-run acceptance → Compose boot → mock activation → Ollama optional → feature guides → operations → contributor path → docs CI → release dry-run。回滚保留上一发布 docs/version，破坏性指南变更需迁移说明。
