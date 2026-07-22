# Evaluator Contract

```text
EvaluatorDefinition {id, type, version, enabled, config}
EvaluatorResult {definitionId, status, score, reasonCode, details,
                 evaluatorType, evaluatorVersion, configDigest}
```

- `status` 为 `PASS`、`FAIL` 或 `ERROR`；布尔评估器的 score 分别为 `1`、`0`、`null`。
- reason code 使用 `EV_<TYPE>_<REASON>` 命名。
- details 序列化后最大 16 KiB，JSON Schema 最多报告 20 个失败路径，不回显原始 Agent 内容或 secret。
- Registry 对未知 type/version、重复 definition ID fail fast。
- 相同输入、定义和版本必须得到字节等价的 canonical result；执行顺序不影响结果顺序或语义。

机器可读契约：`evaluator-definition.schema.json` 与 `evaluator-result.schema.json`。
