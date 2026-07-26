# Feature Specification：Open-source Documentation & Release Experience

- Feature ID：`015-open-source-documentation`
- 状态：Implemented / Verified
- 日期：2026-07-26
- 依赖：001–014；License、文档语言与发布坐标已在本 Feature 澄清记录中收口

## 目的

让新用户在约十分钟步骤量内理解、启动并验证 SpringAgentOps，让贡献者无需掌握全系统即可完成第一个安全变更，并让维护者能够重复发布和支持项目。

## 需求

- **FR-OD-001** README 清楚说明价值、非目标、架构、支持版本、状态、License、安装和最短 Quick Start。
- **FR-OD-002** 提供 Docker Compose 默认部署，不依赖付费云服务，包含健康检查、持久 volume、最小权限与明确 secret 注入。
- **FR-OD-003** Quick Start 提供 mock Agent 必选路径和 Ollama 可选路径，从启动到看到首条 MODEL Trace 步骤量约十分钟。
- **FR-OD-004** 文档覆盖 Starter 配置、Ingestion、Trace UI、Dataset/Evaluation/Baseline/Gate、GitHub App 和安全策略。
- **FR-OD-005** 提供 API/Schema/SDK reference、版本兼容、升级/迁移/回滚和弃用政策。
- **FR-OD-006** 提供贡献环境、SDD+TDD 工作流、模块边界、测试矩阵、提交/PR 模板和至少 5 个 Good First Issue 候选。
- **FR-OD-007** 提供运维手册：备份/恢复、保留、容量、监控、密钥轮换、故障排查与安全升级。
- **FR-OD-008** SECURITY、CODE_OF_CONDUCT、治理、支持渠道和漏洞响应责任完整且互相链接。
- **FR-OD-009** 所有命令/snippet 在干净 Linux 环境自动执行；本地链接、anchors、OpenAPI/examples 和拼写/格式纳入 docs CI。
- **FR-OD-010** 文档不得包含真实 secret、个人路径、内部 host 或不可复制的“魔法步骤”；示例使用安全 placeholder。
- **FR-OD-011** 发布流程生成 changelog、SBOM、checksums、签名 artifact、镜像 provenance 和 release notes。
- **NFR-OD-UX-001** 核心路径使用 plain language、可复制命令、预期输出与恢复步骤；图示有文字替代。
- **NFR-OD-TEST-001** docs-as-code 采用纵向 TDD：先写可执行验收，再补文档/脚本直到通过。

## 验收

全新环境按 Quick Start 看到 MODEL Trace；mock 路径无外部模型账号；停止/重启数据保持；错误 secret/端口冲突有明确排障；全部链接/snippet/API examples 通过；secret scan 无命中；贡献者能运行单模块测试；发布 dry-run 生成 SBOM/checksum/provenance；至少 5 个 issue 可独立领取。

非目标：完整商业支持门户、多语言翻译、Kubernetes/Helm 正式支持、云托管服务、替维护者作法律 License 决策。
