# SpringAgentOps 平台架构

- 状态：Draft
- 目标版本：v0.1.0
- 约束来源：项目宪法、PRD 非功能需求、ADR 提案

## 1. 架构目标

平台需要在保持自托管和本地易用性的同时，可靠接收高频遥测、查询 Trace、异步运行评测，并安全地与 GitHub 集成。MVP 优先降低运维与贡献门槛，不为尚未出现的规模提前引入分布式复杂度。

关键质量属性：

- Starter 同步采集路径不发起网络请求，故障不得影响宿主应用。
- Ingestion 和 Webhook 具备幂等、限流/限额和可观察的部分失败语义。
- Trace 列表 P95 目标小于 500 ms，详情 P95 目标小于 1 s（不含大型内容字段）。
- 异步任务状态可持久化，服务重启后可以继续或明确失败。
- 内容默认不采集，开启后必须在持久化前脱敏。
- 默认部署只需要 MySQL 8.0+ 与本地文件存储，并提供健康/就绪检查。

## 2. 系统上下文

```text
Spring AI App / Other Agent / CI Runner
        │  Starter / Java SDK / REST / OTEL mapping
        ▼
┌──────────────── SpringAgentOps ────────────────┐
│ Ingestion → Trace → Dataset/Evaluation → Policy│
│                    │                     │      │
│ React Console ◀────┴──── REST/SSE ───────┘      │
│ GitHub module ◀──── Webhook / Checks API ──────▶│ GitHub
└───────────────┬─────────────────┬───────────────┘
                ▼                 ▼
           MySQL 8.0+      ContentStore interface
                                  │
                         Local file / S3-compatible
```

### 系统边界

平台负责接收与查询遥测、运行评测、生成比较/门禁结论、管理项目配置和发布 GitHub 检查。目标 Agent、模型供应商、GitHub、身份提供方和底层对象存储均在系统边界之外。

## 3. 容器与部署

| 容器 | 职责 | 主要接口 |
|---|---|---|
| React Console | 项目、Trace、Dataset、Evaluation、Comparison、集成和设置 UI | REST、SSE |
| Spring Boot Application | 模块化单体，承载业务 API、Webhook、认证授权和后台 Worker | HTTPS REST、Webhook、SSE |
| MySQL 8.0+ | InnoDB 事务数据、Outbox、评测状态和普通表 Trace/Span | JDBC |
| Content Store | 大型输入输出与附件；通过接口替换实现 | 内部接口 |

Docker Compose 是 MVP 基线。默认 Content Store 使用本地文件实现；S3 兼容实现作为可选适配器。该口径需在首个涉及大字段的 Feature 中最终批准。

## 4. 后端模块

| 模块 | 核心职责 | 可依赖的公开能力 |
|---|---|---|
| `identity` | 用户身份、会话、Project 角色解析 | 外部身份适配器、`project` 查询接口 |
| `project` | Organization、Project、Environment、成员、API Key | `audit` 事件 |
| `ingestion` | API Key 验证、批量 Schema 校验、脱敏、幂等接收 | `policy`、`trace` 写入接口、Outbox |
| `trace` | Trace/Span 存储、聚合、查询、执行树和成本指标 | Content Store、`project` 授权接口 |
| `dataset` | Dataset、不可变 Version、Test Case、JSONL 导入导出 | Content Store、`audit` |
| `evaluation` | Suite、Run、Evaluator、进度、Baseline、Comparison | `dataset`、`trace`、`policy` |
| `github` | Installation、Repository 绑定、Webhook 幂等、Check Run | `evaluation`、`project`、Outbox |
| `policy` | 采集/脱敏策略、Quality Gate、保留策略 | `audit` |
| `audit` | 追加式审计记录和查询 | 无业务模块反向依赖 |
| `notification` | SSE/内部通知投递 | Outbox |
| `shared` | 技术性基础类型；不得成为业务模型堆放区 | 无 |

模块只能访问自身 Repository。跨模块写操作通过公开应用服务或领域事件完成，并由 Spring Modulith/ArchUnit 测试约束。

## 5. 关键数据流

### 5.1 Trace 上报

```text
Observation
 → Starter 有界内存队列
 → 异步批量/GZIP 上报
 → API Key、大小与 Schema 校验
 → 幂等判断
 → 持久化前脱敏
 → Trace/Span + Outbox 同事务写入
 → 查询聚合与 UI 展示
```

批次允许部分成功。服务端按 Project、Trace ID、Span ID 和 Schema Version 建立幂等语义；精确幂等键由 `001-trace-event-contract` 定义。

### 5.2 Evaluation Run

```text
创建 Run
 → 持久化 PENDING 与不可变执行快照
 → Worker 领取并标记 RUNNING
 → 并发调用目标 Agent
 → 每个 Case 独立记录输出、Trace 和 Evaluator 结果
 → 聚合指标
 → 应用 Quality Gate
 → COMPLETED / FAILED / CANCELLED
```

单个 Case 的失败不终止整次 Run。进程中断后，租约/状态恢复机制必须防止任务永久卡住或重复副作用；具体策略由 Evaluation Feature 的 ADR/Plan 定义。

### 5.3 GitHub Pull Request

```text
Webhook
 → 验证签名、时间窗口、Event/Installation/Delivery ID
 → 幂等记录 Delivery
 → 匹配分支和路径规则
 → 创建 Candidate Evaluation Run
 → 与主分支 Baseline 比较
 → 计算 Quality Gate
 → 创建/更新 Check Run
```

执行故障与质量回归必须使用不同结论，避免把基础设施错误误报为产品退化。

## 6. 数据架构

- MySQL 8.0+ 普通 InnoDB 表保存 Project、Environment、API Key 摘要、Dataset、Evaluation、Policy、GitHub 和 Audit 数据。
- Trace/Span 使用普通 InnoDB 表，并通过数据库唯一约束维持跨时间业务键幂等；查询必须带 Project 条件和合理时间范围，并命中以 `project_id` 与时间/业务标识组成的复合索引。
- 大型内容不进入列表接口，按需通过 Content Store 加载。
- `TraceStore` 与 `ContentStore` 均通过应用接口隔离实现；MVP 不要求 ClickHouse。
- 数据库变更全部由 Flyway 管理，不允许启动时自动改写生产 Schema。
- Trace 内容与元数据采用不同保留周期；普通表按主键或时间游标执行有界批次清理，删除内容时最终删除关联对象，Evaluation 摘要独立保留。
- MVP 不启用物理分区；只有表/索引规模、查询延迟或清理成本持续超过 SLO 时，才基于基准测试和新 ADR 评估 MySQL 身份表/分区数据表拆分、归档或 ClickHouse。

## 7. API 与版本策略

- 公共 REST 路径使用 `/api/v1`。
- OpenAPI 和 JSON Schema 必须在实现前通过校验，并纳入 CI。
- 遥测事件携带 Schema Version；新增可选字段保持向后兼容，删除/改义字段需要新主版本。
- Webhook 保存 Delivery ID，响应应支持安全重试。
- 错误响应使用统一的机器可读 code、用户可读 message、correlation/trace id 和字段级 details；不得暴露秘密或内部堆栈。

## 8. 安全与隔离

- 浏览器用户与 Ingestion API Key 使用不同认证面；API Key 仅在创建时完整展示一次，数据库仅保存安全哈希。
- 所有资源查询必须在后端绑定 Project 范围，不能依赖前端过滤。
- 角色至少包含 OWNER、MAINTAINER、DEVELOPER、VIEWER；权限矩阵由 Identity/Project Feature 固化。
- 内容在持久化之前应用 Project 级脱敏策略，脱敏不可逆。
- GitHub Webhook 验签、重放保护和最小 App 权限是上线前置条件。
- 详细威胁及验证措施见 `threat-model.md`。

## 9. 可观察性与运维

平台自身输出结构化日志、指标和 OpenTelemetry Trace，但不得递归采集秘密或完整 Agent 内容。至少监控：

- Ingestion 接收/拒绝/部分成功率、队列丢弃率和批次大小；
- Trace 查询延迟、表/索引规模和保留清理 backlog；
- Evaluation 吞吐、队列等待、超时、取消和恢复；
- Webhook 验签失败、重复投递和 Check Run 发布失败；
- 脱敏命中、保留任务和对象清理失败。

## 10. 测试策略

- 后端：JUnit 5、AssertJ、Mockito、Testcontainers、REST Assured。
- 模块边界：Spring Modulith Test 与 ArchUnit。
- 前端：Vitest、React Testing Library、MSW、Playwright。
- 契约：OpenAPI/JSON Schema 校验、Webhook fixtures、SDK 兼容测试。
- 安全：跨 Project 越权、脱敏先于持久化、密钥日志泄露、Webhook 重放测试。
- 性能：Starter 同步路径、Ingestion 吞吐、Trace 列表/详情 P95 基准。

## 11. 已知未决事项

身份提供方、Project 与 Organization 的创建边界、默认 Content Store、成本定价来源、跨服务 Trace 完成判定和异步任务租约策略尚未固化。实现前必须在相关 Feature 的 `clarification.md` 或 ADR 中完成决策。
