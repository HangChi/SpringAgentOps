# Feature Specification：Evaluation Runner

- Feature ID：`008-evaluation-runner`
- 状态：Implemented / Contract Validated
- 日期：2026-07-21
- 依赖：007、ADR-0004、Project authorization/audit

## 目的

用不可变 Dataset Version 与 Evaluation Suite 创建可恢复、可取消、受限并发的异步 Evaluation Run，调用受控 Agent endpoint 并保存每个 Case 的输出、Trace 关联与确定结果输入。

## 需求

- **FR-ER-001** 创建/修改 Evaluation Suite，关联 Dataset Version、Agent Endpoint、Evaluator refs、参数、并发和超时。
- **FR-ER-002** 手动创建 Run，冻结 Suite 与 Dataset snapshot，使用 idempotency key 防重复。
- **FR-ER-003** Run 状态 `PENDING/RUNNING/COMPLETED/FAILED/CANCELLED`，Case 状态独立且转换单向。
- **FR-ER-004** 通过持久化 job/outbox 异步执行，服务重启后继续或明确终态失败。
- **FR-ER-005** 记录每 Case 的 Agent 输出 reference、Trace ID、耗时、Token、费用、错误与 evaluator inputs/results。
- **FR-ER-006** 单 Case 失败不终止 Run；超过可配置失败预算时可停止领取新 Case并明确原因。
- **FR-ER-007** 支持协作式取消，未开始 Case 不执行，进行中请求按超时/取消能力结束。
- **FR-ER-008** 提供进度与最终聚合：total/pending/running/pass/fail/error/cancelled。
- **FR-ER-009** Agent endpoint 必须经过 scheme/host/IP/redirect/DNS rebinding 防护；默认拒绝私网、link-local 与 metadata。
- **FR-ER-010** 并发、case 数、timeout、响应大小、Token/费用预算都有硬上限。
- **NFR-ER-REL-001** worker lease、attempt、backoff、heartbeat 与恢复明确；副作用幂等。
- **NFR-ER-SEC-001** endpoint secret 加密/遮蔽，日志与错误不含请求内容或凭据。
- **NFR-ER-TEST-001** 状态机、恢复、取消、SSRF 与并发按纵向 TDD + Testcontainers/WireMock 验证。

## 验收

创建 suite/run 后异步完成；一个 Case 超时其他继续；重启恢复不重复完成 Case；取消停止新工作；相同 key 不重复 Run；恶意私网/redirect/DNS endpoint 被拒绝；并发不超限；进度单调且最终聚合一致。

非目标：内置 Evaluator 算法（009）、Baseline、Quality Gate、分布式消息队列、任意代码执行。
