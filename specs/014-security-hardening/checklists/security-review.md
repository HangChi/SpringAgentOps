# Security Hardening Review

- [x] OIDC/bootstrap 决策已固定，生产环境不提供本地密码认证。
- [x] default Organization 与强制 Project scope 已固定。
- [x] OWNER/MAINTAINER/DEVELOPER/VIEWER 精确授权矩阵已固定。
- [x] API Key show-once、慢哈希、pepper 引用、吊销与轮换策略已固定。
- [x] secret store 和跨日志/指标/trace/error/Actuator/UI 的禁止泄露策略已固定。
- [x] 高危发现默认阻止，Accepted Risk 必须有 owner、时限和补偿控制。
- [x] 回滚不得关闭授权或脱敏，数据库安全修复只允许向前迁移。

评审结论：上述策略是 Feature 014 的发布契约；实现、自动测试、CI 门和
TM-001–020 证据必须同时满足后方可标记完成。
