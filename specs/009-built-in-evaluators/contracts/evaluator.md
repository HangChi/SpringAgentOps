# Evaluator Contract

```text
EvaluatorDefinition {type, version, enabled, config}
EvaluatorResult {status, score?, reasonCode, details, evaluatorType, evaluatorVersion, configDigest}
```

status 仅 PASS/FAIL/ERROR。reason code 以 `EV_<TYPE>_<REASON>` 命名。details 最大 16 KiB、最多 20 field failures，不包含完整 Agent secret/content，除非该内容已经属于授权的 Evaluation result 且仍受显示策略控制。

Registry 对未知 type/version fail fast；同一 Suite 内 definition ID 唯一。
