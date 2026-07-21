# Pull Request Check Quick Start（规格预览）

用 GitHub API stub 发送匹配 path 的 synchronize event，模拟 Evaluation→Comparison→Gate PASSED，确认 Check queued/in_progress/success。再次发送同 delivery/head 不新增；发送新 head 确认旧 Check superseded。
