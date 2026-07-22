# Built-in Evaluators Readiness

Specification、Architecture、Contract 与实现已达到 Merge Ready。

- [x] 九类 evaluator 的 pass/fail/error、边界和 missing 语义明确并实现。
- [x] Regex 使用 RE2J，并限制 pattern/input；JSON Schema 使用 Draft 2020-12 元模式校验。
- [x] 版本化 Registry、Suite 内唯一 ID、启停、顺序独立和 config digest 已验证。
- [x] details 16 KiB 上限、Schema 20 路径上限和不回显输入已验证。
- [x] Suite/Run 不可变快照、Worker 集成和 MySQL V6 迁移已验证。
- [x] JSON Schema 契约与更新后的 Evaluation OpenAPI 已通过机器校验和客户端生成。
