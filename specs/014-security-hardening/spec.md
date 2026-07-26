# Feature Specification：Security Hardening

- Feature ID：`014-security-hardening`
- 状态：Approved
- 日期：2026-07-21
- 依赖：001–013、平台威胁模型

## 目的

把跨 Feature 的身份、Project 控制面、RBAC、API Key、内容策略、审计、保留与供应链安全收敛为可验证的发布门，关闭已知 OQ-003/OQ-004 和威胁模型上线项。

## 需求

- **FR-SH-001** 生产用户入口使用 OIDC Authorization Code + PKCE 和服务端安全 session；本地开发通过显式 bootstrap admin 配置，默认不开放匿名管理。
- **FR-SH-002** MVP UI 以 Project 为中心，内部使用默认 Organization 边界；所有资源与查询强制 Project scope。
- **FR-SH-003** 提供 OWNER/MAINTAINER/DEVELOPER/VIEWER 服务端授权矩阵；前端隐藏不构成授权。
- **FR-SH-004** 支持 Project/Environment 创建、查看、修改、归档；归档阻止新写入但历史按保留策略可读。
- **FR-SH-005** Project API Key 高熵生成、只完整显示一次、安全哈希保存、前缀识别、吊销/轮换与 last-used 摘要。
- **FR-SH-006** 内容采集开关与脱敏规则版本化；JSON Path/Header/Query/regex/fixed key 规则经过安全编译并在持久化前强制执行。
- **FR-SH-007** 关键操作写不可修改的追加式审计，包含主体、时间、Project、动作、目标和前后安全摘要。
- **FR-SH-008** secret/private key/token 通过 secret store 加密，日志/metrics/traces/error/Actuator/前端持久化全部禁止秘密。
- **FR-SH-009** Web 安全基线包含 secure/HttpOnly/SameSite cookie、CSRF、严格 CORS、CSP、frame/content-type/referrer headers 和可信 proxy 配置。
- **FR-SH-010** 执行 Trace/content/GitHub delivery 保留与关联清理，并生成可审计结果；Evaluation summary/Audit 按政策保留。
- **FR-SH-011** CI 启用 dependency、secret、license、SAST/known-vulnerability 扫描与最小权限检查，阻止高严重度未接受风险。
- **FR-SH-012** 威胁模型 TM-001–020 每项关联自动测试或明确人工验证、owner 和残余风险。
- **NFR-SH-SEC-001** 默认拒绝、最小权限、密钥轮换、跨 Project 负向和 secret canary 为 Merge Ready 硬门。
- **NFR-SH-TEST-001** 授权矩阵、浏览器/session、API Key、policy、audit、retention 与供应链使用纵向 TDD/E2E。

## 验收

未认证/越权默认拒绝；四角色矩阵符合契约；API Key 只显示一次且数据库/日志不可恢复；吊销立即生效；采集关闭默认保护；secret canary 穿过所有异常路径不泄露；审计不可由普通用户修改；跨 Project 全资源负例通过；CSP/CSRF/session E2E 通过；保留清理无孤立对象；TM-001–020 均有证据。

非目标：企业 SCIM、复杂 Organization UI、自建密码系统、SIEM 产品、HSM 强制依赖、形式化合规认证。
