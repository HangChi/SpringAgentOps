# Pull Request Check 数据模型

`PrCheckConfiguration(projectId,bindingId,suiteId,baselineChannel,branches,pathRules,enabled,version)`；`PrCheckExecution(repositoryId,prNumber,headSha,configVersion,attempt,status,checkRunId,evaluationRunId,conclusion)`。

唯一 active key：repository+PR+headSha+suite+configVersion。状态 RECEIVED→FILTERING→QUEUED→RUNNING→COMPLETED/SKIPPED/SUPERSEDED/ERROR；终态不可回退。GitHub check ID 与 evaluation ID 创建后不可替换。
