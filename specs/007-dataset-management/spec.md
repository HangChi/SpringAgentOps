# Feature Specification：Dataset Management

- Feature ID：`007-dataset-management`
- 状态：Implemented / Merge Ready
- 日期：2026-07-21
- 依赖：Project authorization、audit port

## 目的

让用户在 Project 内创建可版本化、可审计、可重复评测的 Dataset/Test Case，并通过确定的 JSONL 格式导入导出。

## 需求

- **FR-DS-001** 支持创建、查看、修改、复制和归档 Project-scoped Dataset。
- **FR-DS-002** Dataset 使用不可变已发布 Version；修改已发布内容必须产生新 Version。
- **FR-DS-003** Test Case 包含稳定 ID、名称、输入、期望输出、metadata、tags、enabled。
- **FR-DS-004** JSONL 导入必须先验证全部行，返回行号、字段 path 和 code；存在错误时默认零提交。
- **FR-DS-005** 成功导入作为一个新 Draft Version 原子提交；重复 import key 不创建重复版本。
- **FR-DS-006** 导出指定 Version 为稳定排序 UTF-8 JSONL，可重新导入且语义等价。
- **FR-DS-007** 被 Evaluation Run 引用的 Version 不得修改或删除；Dataset 可归档但历史可读。
- **FR-DS-008** 所有变更写追加式审计摘要，不能把敏感 case 内容写入普通日志/审计 diff。
- **FR-DS-009** 支持 case 上限、文件大小、行长度、JSON 深度和 tags/metadata 限制。
- **NFR-DS-SEC-001** 强制 Project scope，导出防越权；未来 CSV 不在范围，避免公式注入。
- **NFR-DS-TEST-001** CRUD/version/import/export 通过 HTTP + MySQL 8.0 Testcontainers 纵向 TDD 验证。

## 验收

创建并发布 v1；修改生成 v2 且 v1 不变；含第 17 行错误的导入返回精确错误且零提交；有效 JSONL round-trip；并发发布只有一个目标版本号；已引用版本修改被拒绝；跨 Project 访问不泄露；审计不含输入原文。

非目标：Evaluation 执行、Dataset 合并、CSV、在线协作编辑、任意脚本转换。
