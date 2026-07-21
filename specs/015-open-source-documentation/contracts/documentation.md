# Documentation Contract

每个用户指南必须包含：目标、前置、步骤、预期结果、验证、常见失败、清理/回滚、版本范围。每个 reference 必须标明事实源与最后验证版本。

Quick Start 成功信号：健康端点 ready；mock Agent 发送 001-valid payload；Console 列表出现一条含 MODEL Span Trace。CI 从空 Docker state 执行并在结束清理专用资源。

发布包必须关联 source tag、container digest、SBOM、checksum、signature/provenance、migration notes 和 known issues。
