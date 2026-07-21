# Security Baseline Contract

- 浏览器：OIDC session only；no Project API Key storage；CSRF required for mutation。
- 角色：OWNER、MAINTAINER、DEVELOPER、VIEWER；未列出动作默认拒绝。
- Machine ingestion：Project API Key，仅 ingestion scope；不能调用管理/query API。
- 审计 action：PROJECT、MEMBERSHIP、API_KEY、CAPTURE_POLICY、DATASET、BASELINE、GATE、GITHUB_BINDING、RETENTION。
- 安全错误只返回 stable code/requestId，不区分跨 Project “不存在”与“无权访问”。
- CI security gates 与 TM-001–020 evidence matrix 是发布契约的一部分。
