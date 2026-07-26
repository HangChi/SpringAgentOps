# Feature Specification：GitHub App Foundation

- Feature ID：`012-github-app`
- 状态：Implemented / Merge Ready
- 日期：2026-07-26
- 依赖：ADR-0004、Project authorization/audit

## 目的

建立最小权限的 GitHub App 安装、Repository→Project 绑定、Webhook 信任边界和 Delivery 幂等，为 013 PR Check 编排提供可信事件与 installation token port。

## 需求

- **FR-GA-001** 支持 GitHub App installation 创建、更新、暂停、删除与 repository selection 变化。
- **FR-GA-002** 维护者可把 installation 中的 repository 绑定/解绑到一个 SpringAgentOps Project；绑定唯一且可审计。
- **FR-GA-003** Webhook 必须对原始 bytes 验证 `X-Hub-Signature-256` HMAC-SHA256，常量时间比较；失败零处理。
- **FR-GA-004** 以 `X-GitHub-Delivery` 全局唯一记录并防重复，至少保留 30 天；相同 delivery 不重复发布事件。
- **FR-GA-005** 只接受批准的 event/action、JSON content type、body size 和 schema；未知事件安全忽略并计数。
- **FR-GA-006** 验签后把最小事件摘要与 inbox/outbox 原子保存，快速 2xx；业务处理异步且幂等。
- **FR-GA-007** App 私钥与 webhook secret 加密保存、可轮换、永不进入日志/响应/审计摘要。
- **FR-GA-008** installation access token 按需获取、短期缓存于内存、按 repository scope，禁止持久化明文。
- **FR-GA-009** 最小 repository permissions：Metadata read、Pull requests read、Checks write；新增权限必须独立安全评审。
- **FR-GA-010** uninstalled/suspended/removed repository 必须停用绑定并阻止后续 token/API 操作。
- **NFR-GA-REL-001** webhook 重放、并发和 worker crash 不重复业务事件。
- **NFR-GA-SEC-001** 覆盖伪造签名、secret rotation、oversize、event confusion、跨 Project binding 和 token 日志泄露。
- **NFR-GA-TEST-001** 使用官方形状 fixtures、GitHub API stub 和 Testcontainers 按纵向 TDD 验证。

## 验收

有效 installation/repository webhook 建立状态；错误签名 401/零写入；重复 Delivery 只发布一次；repository removal 立即停用；跨 Project 绑定冲突拒绝；轮换窗口接受新旧 secret 后淘汰旧值；日志 canary 无 secret/token；权限清单无 Contents/Admin 等非必要权限。

非目标：PR 路径匹配、Evaluation Run、Check Run 输出（013）、OAuth 用户登录、读取仓库内容。
