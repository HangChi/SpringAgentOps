# SpringAgentOps 威胁模型

- 状态：Draft
- 方法：资产/信任边界 + STRIDE
- 目标版本：v0.1.0
- 复核时点：新增外部入口、认证方式、存储后端或 GitHub 权限时

## 1. 范围与安全目标

范围包括 React Console、Spring Boot 应用、Starter/SDK、Ingestion API、Evaluation Runner、MySQL 8.0+、Content Store 和 GitHub App 集成。

安全目标：

1. 不让 Prompt、模型输出、工具参数/结果、密钥和身份凭据意外泄露。
2. 确保用户只能访问被授权 Project 的数据和操作。
3. 确保 Trace、评测和 GitHub 检查的来源、完整性和幂等性可验证。
4. 防止遥测或评测负载耗尽宿主应用和平台资源。
5. 为关键安全与治理变更保留不可篡改的审计证据。

## 2. 关键资产

| 资产 | 风险 |
|---|---|
| Project API Key、浏览器会话、GitHub 凭据 | 被盗用后可伪造遥测、读取数据或操作仓库检查 |
| 模型/工具输入输出与错误 | 可能含个人信息、业务秘密、访问令牌或 Prompt |
| Trace/Span 与评测结果 | 被篡改会导致错误诊断或错误质量门禁 |
| Dataset 与期望输出 | 可能含专有测试数据，污染会破坏评测可信度 |
| Quality Gate/Baseline | 被篡改可绕过回归检查 |
| AuditRecord | 被删除或伪造会失去追责能力 |
| 系统容量与模型预算 | 滥用会造成拒绝服务和非预期费用 |

## 3. 信任边界与入口

```text
[Untrusted Agent Process]
   └─ HTTPS + Project API Key ──▶ [Ingestion Boundary]

[User Browser]
   └─ HTTPS + User Session ─────▶ [Application Boundary]

[GitHub]
   └─ Signed Webhook ───────────▶ [GitHub Webhook Boundary]

[Evaluation Worker]
   └─ Outbound HTTPS ───────────▶ [Untrusted Agent Endpoint]

[Application]
   ├─ JDBC ─────────────────────▶ [MySQL 8.0+ / InnoDB]
   └─ ContentStore API ─────────▶ [File/S3 Storage]
```

所有外部负载均视为不可信，包括来自已认证客户端的 Attributes、文件、URL、错误信息和模型输出。

## 4. 威胁与缓解

| ID | STRIDE | 场景 | 主要缓解 | 验证 |
|---|---|---|---|---|
| TM-001 | Spoofing | 攻击者猜测或窃取 Project API Key 后伪造 Trace | 高熵 Key；仅展示一次；安全哈希；可吊销；TLS；按 Project 限流 | Key 哈希/吊销集成测试；日志扫描 |
| TM-002 | Spoofing | 伪造 GitHub Webhook | 校验签名、Event、Installation、时间窗口；秘密轮换 | 官方 fixture、错误签名与过期重放测试 |
| TM-003 | Tampering | 重放 Trace 批次或 Webhook 创建重复数据/Run | Trace+Span 幂等键；Delivery ID 唯一；事务写入 | 重复与并发投递测试 |
| TM-004 | Tampering | 修改 Dataset、Baseline 或 Gate 影响结论 | Project RBAC；不可变 DatasetVersion；审计；版本化 Gate | 授权矩阵与不可变性测试 |
| TM-005 | Repudiation | 用户否认修改采集/脱敏策略 | 追加式 AuditRecord，记录主体、时间、资源与前后摘要 | 审计覆盖测试；普通用户删除拒绝测试 |
| TM-006 | Information Disclosure | 默认采集 Prompt、工具参数或模型输出 | 内容默认关闭；显式 Project 开关；未采集状态显式建模 | 默认配置和 UI/API 测试 |
| TM-007 | Information Disclosure | 脱敏在持久化之后执行，原文残留 | Ingestion 流水线强制先脱敏后落库/Outbox；不可逆替换 | Spy Repository/集成测试证明原文从未写入 |
| TM-008 | Information Disclosure | Key、Token、Cookie 或错误堆栈进入日志 | 结构化安全日志；字段 denylist；统一错误映射；日志测试 | secret canary 扫描与异常路径测试 |
| TM-009 | Information Disclosure | 跨 Project IDOR 查询 Trace/Dataset | Repository 查询强制带 Project scope；服务端授权；不信任路径 ID | 每个资源的跨租户负向测试 |
| TM-010 | Information Disclosure | 浏览器保存长期 Project API Key | UI 仅用用户会话；Project Key 不发送给浏览器持久存储 | E2E 与浏览器存储检查 |
| TM-011 | Information Disclosure | 大对象 URL 可被猜测或长期共享 | 不暴露存储路径；短时授权或后端流式代理；Project 校验 | 越权与过期访问测试 |
| TM-012 | Denial of Service | 超大/深层 JSON、GZIP bomb、高频批次耗尽资源 | 压缩前后大小上限、批次/字段/深度限制、超时、限流 | 边界、压缩炸弹与负载测试 |
| TM-013 | Denial of Service | Starter 队列或重试拖垮宿主应用 | 有界内存队列、有限重试/退避、丢弃策略、同步路径无网络 | 失败隔离与性能测试 |
| TM-014 | Denial of Service | Evaluation 并发和 PR 触发造成模型费用激增 | 并发/Case/费用上限、路径规则、取消、幂等、预算指标 | 限额与并发集成测试 |
| TM-015 | Elevation of Privilege | 仅靠前端隐藏按钮绕过角色限制 | 后端方法/API 授权；默认拒绝；角色矩阵 | OWNER/MAINTAINER/DEVELOPER/VIEWER 参数化测试 |
| TM-016 | Elevation of Privilege | 恶意 URL 使 Runner 访问内网/元数据服务（SSRF） | Endpoint allowlist/验证；禁止 link-local/metadata；出站网络策略 | 私网、重定向和 DNS rebinding 测试设计 |
| TM-017 | Tampering | 恶意模型输出通过 Console 触发 XSS | React 默认转义；不渲染未净化 HTML；CSP | XSS payload 组件/E2E 测试 |
| TM-018 | Tampering | JSONL/CSV 导出触发表格公式注入 | JSONL 为默认交换格式；未来 CSV 导出需公式转义 | 导出安全测试 |
| TM-019 | Information Disclosure | Prompt/工具内容通过平台自身遥测二次外泄 | 平台遥测只记录白名单元数据；禁止完整内容和秘密 | telemetry exporter 断言测试 |
| TM-020 | Elevation of Privilege | GitHub App 权限过宽或私钥泄露 | 最小权限、凭据加密、轮换、安装级 token、禁止日志输出 | 权限清单评审与 secret scan |

## 5. 安全要求映射

- `FR-SECURITY-001..007`：默认不采集、显式开启、持久化前脱敏、规则与审计。
- `NFR-SEC-001..006`：认证、Key 哈希、Webhook 验签、秘密日志保护、浏览器 Key 与 Project 隔离。
- `NFR-REL-001/004`：Ingestion 与 Webhook 幂等。
- `NFR-PERF-001/002`：Starter 故障隔离。
- `FR-AUDIT-001..003`：关键变更的追加式审计。
- `FR-RETENTION-001..003`：最小化数据持有和关联清理。

## 6. 上线前安全关卡

- 没有未缓解的 Critical/High 威胁。
- 所有生产入口启用认证、授权、TLS 假设和输入上限。
- 跨 Project 负向测试、脱敏先于持久化测试、密钥日志扫描通过。
- GitHub App 权限与 Webhook 重放策略已评审。
- 数据保留与删除任务覆盖数据库和 Content Store。
- 依赖与容器镜像扫描无阻塞高危漏洞，或存在有期限的书面例外。
- 已配置私密安全报告渠道和响应责任人。

## 7. 残余风险与待决策

身份提供方、凭据加密设施、Agent Endpoint SSRF 策略、对象存储访问方式和 GitHub App 最小权限仍待相应 Feature 决策。在这些事项关闭前，不应声称生产就绪。
