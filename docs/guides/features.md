# 功能指南

## Starter 与 Ingestion

Starter 默认关闭且默认不采集内容。依赖坐标、配置项、队列满策略、重试和 HTTP stub 验收见
[Starter Quick Start](../../specs/002-spring-boot-starter/quickstart.md)。Trace Batch 的认证、
幂等键、部分接收和错误语义见 [Ingestion Quick Start](../../specs/003-trace-ingestion/quickstart.md)。

## Trace Console

Trace 列表支持时间、状态、环境、服务、Agent、模型、工具和 Trace ID 筛选；详情页展示执行树、瀑布、
Token、费用状态和按需内容。运行与测试见
[Trace Console Quick Start](../../specs/006-react-trace-console/quickstart.md)。

## Dataset、Evaluation、Baseline 与 Gate

Dataset 由可变元数据、不可变 Version 和原子 JSONL 导入组成。Evaluation Suite 固定数据集版本、Agent
配置和 Evaluator 快照；Runner 支持预算、取消、租约恢复。Baseline Comparison 比较两次已完成 Run，
Quality Gate 用版本化规则返回 `PASSED`、`FAILED` 或 `NOT_EVALUATED`。

- [Dataset](../../specs/007-dataset-management/quickstart.md)
- [Evaluation Runner](../../specs/008-evaluation-runner/quickstart.md)
- [Built-in Evaluators](../../specs/009-built-in-evaluators/quickstart.md)
- [Baseline Comparison](../../specs/010-baseline-comparison/quickstart.md)
- [Quality Gate](../../specs/011-quality-gate/quickstart.md)

## GitHub App 与 PR Check

GitHub App 负责 installation 同步、Repository 绑定、Webhook 验签和短期 token；PR Check 把受信任的
PR 事件转换为幂等 Evaluation、Comparison 和 Check Run。生产配置前必须阅读
[GitHub App Quick Start](../../specs/012-github-app/quickstart.md)与
[PR Check Quick Start](../../specs/013-pr-check-run/quickstart.md)。

## 安全

Project 授权、一次展示 API Key、默认内容关闭、保留策略和审计是平台能力，不是部署建议。部署者还需
配置 OIDC、TLS、secret store、备份与告警。事实源见[安全加固 Quick Start](../../specs/014-security-hardening/quickstart.md)
和[安全策略](../../SECURITY.md)。
