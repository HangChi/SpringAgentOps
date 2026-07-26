# Open-source Documentation 澄清

- Quick Start 主路径使用内置 mock Agent，保证确定、离线且无 API 费用；Ollama 是可选真实模型路径。
- “十分钟”是步骤与人工操作目标，不承诺镜像下载受慢网络影响的墙钟时间；CI 记录执行时长供优化。
- Compose 默认只暴露必要 host ports，数据库/object storage 不对公网；secret 通过 `.env` 示例占位，真实 `.env` gitignored。
- 文档版本与 release tag 对齐；main 文档明确“开发版”，发布文档不可指向未发布契约。
- License 决策为 Apache-2.0，仓库根目录 `LICENSE` 是法律文本事实源。
- Good First Issue 必须有范围、验收、文件入口、测试命令、非目标和无隐藏依赖。
- 首版文档以中文为主，公共 API、Schema、artifact、镜像和代码 identifiers 保持英文。
- Maven Group ID 使用 `io.springagentops`；发布镜像使用
  `ghcr.io/hangchi/springagentops/app` 与 `ghcr.io/hangchi/springagentops/console`。
