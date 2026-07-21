# Open-source Documentation 澄清

- Quick Start 主路径使用内置 mock Agent，保证确定、离线且无 API 费用；Ollama 是可选真实模型路径。
- “十分钟”是步骤与人工操作目标，不承诺镜像下载受慢网络影响的墙钟时间；CI 记录执行时长供优化。
- Compose 默认只暴露必要 host ports，数据库/object storage 不对公网；secret 通过 `.env` 示例占位，真实 `.env` gitignored。
- 文档版本与 release tag 对齐；main 文档明确“开发版”，发布文档不可指向未发布契约。
- License 推荐 Apache-2.0，但创建 LICENSE 前必须由维护者显式确认；这是 015 Contract/Implementation Ready 阻塞项。
- Good First Issue 必须有范围、验收、文件入口、测试命令、非目标和无隐藏依赖。
- 首版英文/中文策略由维护者批准；当前仓库中文为主，公共 API identifiers 保持英文。
