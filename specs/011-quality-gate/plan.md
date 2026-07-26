# Quality Gate 技术计划

`evaluation` 模块包含 Gate aggregate、versioned rule definitions 与 pure GateEngine。应用服务校验 Project/comparison/gate version 后执行全部 compiled rules，保存 immutable result/digest 并发布安全摘要事件。

TDD：create/version → 每类规则 → equality boundary → missing/coverage → multi-rule precedence → order independence → audit/history → isolation/API。规则实现注册表封闭于已批准 types，不执行用户表达式。

回滚停用 Gate 或切回前一 active version；历史 evaluation 不重算。

## 已实现决策

- `quality_gate` 保存 active/latest version 指针，`quality_gate_version` 和 `quality_gate_evaluation` 只追加不可变记录。
- 规则类型由 Java enum、OpenAPI 与 JSON Schema 共同封闭；不接受表达式或脚本。
- GateEngine 对 rule id 排序后计算 SHA-256 result digest，规则声明顺序不影响结果。
- 更新 Gate 创建并激活单调递增的新版本；回滚通过激活历史版本完成。
- 相同 gate version 与 comparison 只保存一个结果；重放直接返回历史结果。
- 事件只发布 evaluation、scope、状态、失败 rule id 与 digest，不包含 Case、阈值或实际值。
