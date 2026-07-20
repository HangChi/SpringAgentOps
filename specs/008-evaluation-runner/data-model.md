# Evaluation Runner 数据模型

`EvaluationSuite(id,projectId,revision,datasetVersionId,endpointRef,evaluatorRefs,limits)`；`EvaluationRun(id,snapshot,status,cancellationRequested,aggregate)`；`CaseExecution(runId,caseId,status,attempt,lease,outputRef,traceId,metrics,error)`。

状态转换：PENDING→RUNNING→COMPLETED/FAILED/CANCELLED；Case PENDING→RUNNING→PASSED/FAILED/ERROR/CANCELLED。终态不可回退。aggregate 必须可由 Case 终态重新计算并与缓存值一致。
