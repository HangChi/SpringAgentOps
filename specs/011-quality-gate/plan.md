# Quality Gate 技术计划

`evaluation` 模块包含 Gate aggregate、versioned rule definitions 与 pure GateEngine。应用服务校验 Project/comparison/gate version 后执行全部 compiled rules，保存 immutable result/digest 并发布安全摘要事件。

TDD：create/version → 每类规则 → equality boundary → missing/coverage → multi-rule precedence → order independence → audit/history → isolation/API。规则实现注册表封闭于已批准 types，不执行用户表达式。

回滚停用 Gate 或切回前一 active version；历史 evaluation 不重算。
