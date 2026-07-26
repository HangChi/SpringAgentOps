# TM-001–020 Security Evidence

评审日期：2026-07-26。高危接受项：无。所有残余风险均由对应 owner 在常规依赖升级和发布评审中持续复核。

| Threat | Evidence type and control | Owner | Residual risk |
|---|---|---|---|
| TM-001 API key spoofing | 自动：`ApiKeyServiceTest`, `AuthenticationIngestionHttpTest`, `MysqlSecurityPersistenceIntegrationTest` 验证慢哈希、pepper、常量时间比对、吊销 | Security | Low：在线凭据仍需按周期轮换 |
| TM-002 forged webhook | 自动：`GitHubWebhookVerifierTest`, `GitHubWebhookReceiverTest` 验证签名和 fail-closed secret provider | Integrations | Low：GitHub signing secret 由外部 secret store 托管 |
| TM-003 replay/idempotency | 自动：ingestion request-id 与 GitHub delivery 重放测试；数据库唯一约束 | Backend | Low：保留窗口外的重复请求按新请求处理 |
| TM-004 dataset/baseline/gate tamper | 自动：dataset、baseline、quality-gate MySQL 集成测试和 Project authorizer | Evaluation | Low：OWNER/MAINTAINER 仍是受信变更主体 |
| TM-005 audit tamper | 自动：`AuditSummaryTest`, `MysqlSecurityPersistenceIntegrationTest`；运行时端口只有 append，数据库账号契约只授予 INSERT/SELECT | Security | Low：数据库管理员仍属于基础设施信任边界 |
| TM-006 content over-collection | 自动：`CapturePolicyServiceTest` 验证默认关闭和策略缺失时 fail closed | Security | Low：启用采集后的业务数据分类由 Project owner 负责 |
| TM-007 pre-persistence redaction bypass | 自动：`TraceIngestionHttpTest.secretCanaryIsReplacedBeforeWriteAndNeverAppearsInEventOrResponse` | Ingestion | Low：新增写入路径必须复用 RedactionPolicyPort |
| TM-008 secret leakage | 自动：API key、bootstrap、ingestion error、GitHub token、evaluation detail canary 测试；前端 storage 测试 | Security | Low：第三方基础设施日志遵循部署方控制 |
| TM-009 cross-Project access | 自动：`CrossProjectAuthorizationTest` 生成 trace/dataset/evaluation/GitHub 全资源负例 | Security | Low：数据库管理员属于显式信任边界 |
| TM-010 browser persistence theft | 自动：`trace-console.spec.ts` 与 React tests 验证 local/session storage 为空；Secure/HttpOnly/SameSite cookie 配置 | Frontend | Low：终端设备恶意扩展不在服务端控制范围 |
| TM-011 content URL disclosure | 自动：trace query content state/opaque-reference tests；不返回存储后端 URL | Trace | Low：有权读取者可读取其 Project 内容 |
| TM-012 JSON/gzip resource exhaustion | 自动：`TraceIngestionHttpTest` 的 payload、batch、解压和错误边界测试 | Ingestion | Low：集群级带宽耗尽由网关限流补充 |
| TM-013 starter queue overload | 自动：starter queue/overflow/retry tests 和 bounded queue 配置 | SDK | Low：调用方可选择丢弃或背压策略 |
| TM-014 evaluation cost abuse | 自动：evaluation concurrency、timeout、endpoint policy 与 quality gate tests | Evaluation | Low：Project OWNER 配置的合法高成本运行仍可消耗配额 |
| TM-015 role escalation | 自动：`ProjectAuthorizationPolicyTest`, `ProjectManagementTest` 覆盖四角色和 membership 变更 | Security | Low：OWNER 是 Project 内最终授权主体 |
| TM-016 SSRF | 自动：`EvaluationEndpointPolicyTest` 拒绝私网、凭据、query secret 与解析漂移 | Evaluation | Low：批准的公共 endpoint 仍由网络出口策略监控 |
| TM-017 XSS | 自动：React 默认转义、CSP/header 测试和 Playwright E2E；无危险 HTML 注入路径 | Frontend | Low：依赖组件新增渲染 API 时需重新评审 |
| TM-018 CSV/formula injection | 人工：当前导入导出契约仅支持 JSONL，不提供 CSV 表面；每次新增 CSV 功能由 Dataset owner 评审转义 | Dataset | Low：用户自行转换 JSONL 为 CSV 不在产品边界 |
| TM-019 telemetry cardinality/leakage | 自动：queue metrics cardinality、secret-free diagnostics、ingestion error canary tests | Observability | Low：部署方自定义 instrumentation 需遵守同一禁密契约 |
| TM-020 excessive GitHub App permissions | 自动：manifest/permission tests；人工：发布前 Integrations owner 对照最小 read/write 权限复核 App manifest | Integrations | Low：GitHub installation 管理员可扩大仓库安装范围 |
