# Built-in Evaluators 追踪矩阵

| Requirements | Implementation / tests |
|---|---|
| FR-EV-001/004 | `BuiltInEvaluators`; `BuiltInTextEvaluatorsTest` |
| FR-EV-002/003/009 | `EvaluatorRegistry`; `EvaluatorRegistryTest`; Runner 快照集成测试 |
| FR-EV-005 | RE2J adapter；`BuiltInRegexEvaluatorTest` |
| FR-EV-006 | Draft 2020-12 元模式校验；`BuiltInStructuredEvaluatorsTest` |
| FR-EV-007 | Tool Called/Sequence；`BuiltInStructuredEvaluatorsTest` |
| FR-EV-008 | Latency/Token/Cost；`BuiltInThresholdEvaluatorsTest` |
| FR-EV-010 | 内置注册表仅包含九类确定性 evaluator |
| NFR-EV-TEST-001 | per-type pass/fail/error、100 次字节确定性、MySQL 端到端测试 |
| NFR-EV-SEC-001 | RE2J、input/pattern limits、details 16 KiB、Schema paths 20 |
