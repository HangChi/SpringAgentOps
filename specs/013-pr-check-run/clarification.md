# Pull Request Check Run 澄清

- 默认触发 opened/reopened/synchronize/ready_for_review；closed/draft 不新建，已有 active run 可取消。
- path 规则按仓库相对 POSIX path、gitignore 风格；exclude 优先，至少一个 include 命中才触发；无 include 表示全部。
- changed-files API 分页/截断/权限失败时 Check 以 neutral `TRIGGER_NOT_EVALUATED` 完成，不静默跳过或全量触发。
- Check name 稳定为 `SpringAgentOps / <suite>`；同 name/head 的 attempt 使用 external_id 幂等关联。
- Candidate 只是 head SHA + 配置好的 Agent endpoint/revision metadata；本 Feature 不执行 PR 代码。
- 主要失败最多 10 条、summary 遵守 GitHub 限制，内容经过安全格式化；完整详情只在授权平台 URL。
- rerequest 不改变 Baseline/Gate version snapshot，除非用户从平台显式启动新配置运行。
