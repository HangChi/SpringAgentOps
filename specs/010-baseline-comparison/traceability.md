# Baseline Comparison 追踪矩阵

| Requirements | 实现与测试证据 |
|---|---|
| FR-BC-001/002/008 | `JdbcBaselineComparisonManagement`；MySQL baseline 乐观锁、审计、Project scope 测试 |
| FR-BC-003 | Dataset Version 前置校验与零写入集成测试 |
| FR-BC-004/006 | `ComparisonEngineTest` golden、zero、missing、currency、coverage 测试 |
| FR-BC-005 | Case 五分区互斥、完备、顺序无关测试 |
| FR-BC-007 | V7 comparison 存储、幂等回放、不可变输入和 digest 集成测试 |
| NFR-BC-PERF-001 | 10,000 Case 确定性与受限耗时测试 |
| NFR-BC-TEST-001 | REST/MySQL、OpenAPI 生成客户端、JSON Schema、全量 Maven reactor |
