# Open-source Documentation 追踪矩阵

| Requirements | 实现与验证证据 |
| --- | --- |
| FR-OD-001/003、NFR-UX | T010、T030–040；README、十分钟 Quick Start、mock/Ollama Agent；两条路径均输出 `MODEL trace verified` |
| FR-OD-002 | T020；Compose 健康检查、只暴露 loopback Console、只读容器、持久 volume；clean-room 构建和重启后旧 Trace 查询通过 |
| FR-OD-004/005 | T050；`docs/guides`、`docs/reference` 与各 Feature 事实源链接；契约校验通过 |
| FR-OD-006/008 | T070–080；贡献指南、PR 模板、治理、支持、安全策略及 6 个 Good First Issue 候选 |
| FR-OD-007 | T060；运维手册覆盖备份恢复、保留容量、监控、轮换、排障和安全升级 |
| FR-OD-009/010 | T090；docs workflow、`validate_docs.py`、markdownlint、契约/示例校验与安全基线；198 个 Markdown 文件链接/anchor 扫描通过 |
| FR-OD-011 | T100；release workflow、dry-run bundle、CycloneDX SBOM、checksum、Sigstore、provenance、changelog 与 release notes |
| NFR-TEST | T010–110；3 个文档交付测试、4 个安全基线测试、12 个前端测试、全量 Maven `verify`（后端 261 项，reactor 全部成功） |
