# Security Hardening Quick Start

生产用户通过 OIDC 登录。首位 OWNER 只能由显式 subject/email allowlist 引导；本地开发也可使用显式配置、一次性消费的 bootstrap token。两种入口默认均关闭，匿名管理访问默认拒绝。

创建 Project、Environment 与 API Key 后，应立即保存只显示一次的原始 key。数据库仅保存慢哈希、随机盐和外部 pepper 引用；吊销立即生效，轮换只在配置的重叠窗口内接受旧 key。

浏览器部署必须使用 HTTPS。默认 session cookie 为 Secure、HttpOnly、SameSite=Lax；CORS origin 必须显式配置。默认不信任转发头，只有在基础设施明确限定可信代理后才能覆盖。

本地发布前验证：

```powershell
mvn.cmd --batch-mode --no-transfer-progress test
python -m unittest tools.security.test_verify_security_baseline
python tools/security/verify_security_baseline.py
pnpm --dir frontend test
pnpm --dir frontend build
pnpm --dir frontend test:e2e
```

最后检查跨 Project 负例、secret canary、追加式审计和 `threat-evidence.md`。任何高危发现都必须修复，或在 `accepted-risks.json` 记录 owner、到期日与补偿控制后才能发布。
