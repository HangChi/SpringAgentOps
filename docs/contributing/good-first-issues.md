# Good First Issue 候选

以下候选互相独立，没有未列出的前置实现。领取前创建 Issue 并确认无人处理。

## 1. 为 Cursor 错误补充 HTTP 示例

- 范围：为 Trace Query `INVALID_CURSOR` 增加安全请求/响应 fixture。
- 文件入口：`specs/005-trace-query-api/contracts/`、`tools/contract-validation/`。
- 验收：正反例通过契约校验，fixture 无真实 token。
- 测试：`python tools/contract-validation/validate_contracts.py`。
- 非目标：修改 Cursor 编码或 API。

## 2. 增加 Starter 配置表格生成检查

- 范围：从 configuration metadata 生成 Markdown 表格并检测漂移。
- 文件入口：`sdk/spring-agentops-spring-boot-starter/`、`tools/docs/`。
- 验收：新增属性会导致检查失败，生成结果链接到 Starter Quick Start。
- 测试：`python -m unittest tools/docs/test_documentation_delivery.py`。
- 非目标：修改 Starter 默认值。

## 3. 增加 Dataset JSONL 小型示例

- 范围：添加 3 行合成客服测试数据，覆盖 tags 和 metadata。
- 文件入口：`specs/007-dataset-management/contracts/`。
- 验收：可导入、导出往返一致，不含个人数据。
- 测试：`./mvnw -pl backend -Dtest=DatasetJsonlCodecTest test`。
- 非目标：新增 Schema 字段。

## 4. 改进 Quick Start 端口冲突诊断

- 范围：让 clean-room 脚本在 8080 被占用时输出进程无关的恢复建议。
- 文件入口：`tools/quickstart/`、`docs/getting-started/quickstart.md`。
- 验收：可控端口占用测试失败并给出替代 host port 方法。
- 测试：`python -m unittest tools/docs/test_documentation_delivery.py`。
- 非目标：自动终止任何进程。

## 5. 添加 Evaluation 预算失败示例

- 范围：为 Token 或费用预算耗尽增加确定性 API fixture。
- 文件入口：`specs/008-evaluation-runner/contracts/`、`backend/src/test/`。
- 验收：错误 code、审计摘要和终态由自动测试覆盖。
- 测试：`./mvnw -pl backend -Dtest=EvaluationContractTest test`。
- 非目标：改变预算算法。

## 6. 增加本地备份恢复演练脚本

- 范围：为 Compose MySQL 与 ContentStore 生成本地备份并恢复到新 Compose project。
- 文件入口：`tools/operations/`、`docs/operations/runbook.md`。
- 验收：恢复后 mock Trace 可查询，临时目录和凭据不入库。
- 测试：新增 opt-in Docker 集成测试并记录清理命令。
- 非目标：生产云备份、加密密钥托管。
