# Feature Specification：Trace Ingestion

- Feature ID：`003-trace-ingestion`
- 状态：Implemented
- 目标版本：v0.0.1
- 创建日期：2026-07-21
- 依赖：`001-trace-event-contract`、`002-spring-boot-starter`、ADR-0001、ADR-0002

## 目的

实现 001 定义的 Trace Batch HTTP 信任边界：认证 Project、限制并解析请求、逐项校验、脱敏、幂等判定并把规范化写命令交给稳定端口，同时保证部分成功和安全重试语义。

## 范围

包含 API Key 认证适配、GZIP/大小防护、Schema 与语义两级校验、请求/Span 幂等协调、服务端脱敏、202/207/错误响应、限流入口、指标和审计事件。非目标：数据库 Schema 或物理存储策略、Trace 查询、ContentStore 实现、Starter 和 Console；持久化只通过 Trace Storage 公开端口协作。

## 功能需求

- **FR-ING-001** 必须精确实现 001 的 `POST /api/v1/ingestion/traces:batch`，不得复制或改义 Schema。
- **FR-ING-002** 必须从 Project API Key 得到唯一 Project scope；请求体不得选择 Project。
- **FR-ING-003** 必须先限制压缩体、流式解压和结构深度，再解析 JSON；超限返回 413。
- **FR-ING-004** 必须先验证 Batch 外壳，再逐 Trace/Span 执行 Schema 与跨字段语义校验。
- **FR-ING-005** 必须在任何 Repository、ContentStore、Outbox 或应用事件之前执行 Project 脱敏策略。
- **FR-ING-006** 必须实现 Project 范围的 Idempotency-Key + payload digest 语义和至少 24 小时保留端口。
- **FR-ING-007** 必须以 `(projectId, traceId, spanId)` 和规范 digest 判定 ACCEPTED、DUPLICATE、SPAN_CONFLICT。
- **FR-ING-008** 有效外壳中的 item 必须独立处理，按 001 返回 202 或 207 与 JSON Pointer error。
- **FR-ING-009** 必须拒绝不支持的 Content-Type/Encoding/Schema Version，并且整体失败不提交任何 item。
- **FR-ING-010** 必须公开 `TraceWritePort`、`IdempotencyPort`、`RedactionPolicyPort`、`ProjectKeyAuthenticator`，不得访问其他模块 Repository。
- **FR-ING-011** 必须提供 Project 级速率/配额入口、429 Retry-After 和可观察的接受/拒绝/部分成功指标。
- **FR-ING-012** 错误响应和日志不得包含 API Key、原始 Content、脱敏前值或内部堆栈。

## 非功能与安全需求

- **NFR-ING-REL-001** 并发重复请求必须收敛到首次响应，不承诺 exactly-once 传输但不得重复副作用。
- **NFR-ING-PERF-001** 解析与校验必须有固定上限和超时；不得把完整 body 写入普通日志。
- **NFR-ING-SEC-001** 覆盖 TM-001、003、006–009、012、019；跨 Project key、字段走私和 GZIP bomb 必须有负向测试。
- **NFR-ING-TEST-001** 采用纵向 TDD：一个公开 HTTP 行为测试、最小实现、重构，再进入下一行为。

## 验收场景

1. 有效 batch 认证后脱敏并交给 write port，返回 202。
2. 一个 Span 语义冲突而其他有效，提交有效 item 并返回 207 精确 path/code。
3. 相同 Key/相同 bytes 并发投递只产生一次 write，响应一致。
4. 相同 Key/不同 payload 返回 409 且不写入。
5. API Key 属于另一 Project 时不得影响或探测目标 Project。
6. 解压后超过 10 MiB 时在 JSON 解析前返回 413。
7. secret canary 在 write port、事件、日志和响应均不可见。
8. 401、415、400、429、503 均符合 001 schema 和 retry header 约束。

## 非目标与完成条件

本 Feature 不决定数据库 Schema、索引/分区策略和静默完成窗口。完成需四个 Gate、001 provider contract、HTTP/并发/安全集成测试及模块边界测试通过。
