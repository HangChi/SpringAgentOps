# Quality Gate Quick Start

前置条件：Project 中已有一个 immutable Baseline Comparison。下例创建成功率下降不超过 2%、P95
增长不超过 10%、security evaluator 零失败，并要求两个核心 Case 全部通过的 Gate。

```http
POST /api/v1/projects/project-alpha/quality-gates
Content-Type: application/json

{
  "name": "main-release",
  "enabled": true,
  "rules": [
    {
      "id": "success-rate",
      "type": "SUCCESS_RATE_MAX_DROP_PERCENT",
      "threshold": 2,
      "missingPolicy": "NOT_EVALUATED",
      "minCoverage": 0.9
    },
    {
      "id": "p95-latency",
      "type": "P95_LATENCY_MAX_INCREASE_PERCENT",
      "threshold": 10,
      "missingPolicy": "NOT_EVALUATED",
      "minCoverage": 0.9
    },
    {
      "id": "security",
      "type": "SECURITY_EVALUATOR_ZERO_FAILURES",
      "missingPolicy": "FAIL",
      "evaluatorSelector": {"type": "security"}
    },
    {
      "id": "core-cases",
      "type": "CORE_CASES_MUST_PASS",
      "missingPolicy": "FAIL",
      "caseIds": ["login", "checkout"]
    }
  ]
}
```

响应的 `activeVersion` 与 `latestVersion` 都是 `1`。执行当前 active version：

```http
POST /api/v1/projects/project-alpha/quality-gates/{gateId}/evaluations
Content-Type: application/json

{"comparisonId":"{comparisonId}"}
```

响应列出全部 `ruleResults`，不会在第一条失败后短路。相同 GateVersion 与 Comparison 会返回同一历史
evaluation 和 `resultDigest`。缺失 measurement 或 coverage 不足返回 `NOT_EVALUATED`；显式
`missingPolicy: FAIL` 才会把缺失输入提升为 `FAILED`。

修改配置会创建并激活版本 2，必须传最新版本：

```http
PUT /api/v1/projects/project-alpha/quality-gates/{gateId}
Content-Type: application/json

{
  "name": "main-release",
  "enabled": false,
  "rules": [
    {
      "id": "success-rate",
      "type": "SUCCESS_RATE_MAX_DROP_PERCENT",
      "threshold": 2,
      "missingPolicy": "NOT_EVALUATED",
      "minCoverage": 0.9
    }
  ],
  "expectedVersion": 1
}
```

禁用版本的执行结论为 `NOT_EVALUATED`，逐规则 reason 为 `DISABLED`。回切版本 1：

```http
POST /api/v1/projects/project-alpha/quality-gates/{gateId}/versions/1/activate
```

回切不会重算或修改任何历史 evaluation。跨 Project 的 Gate、Comparison 或 evaluation 查询均拒绝。
