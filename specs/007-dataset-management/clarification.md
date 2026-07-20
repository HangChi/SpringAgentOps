# Dataset Management 澄清

- Dataset 状态 `ACTIVE/ARCHIVED`；Version 状态 `DRAFT/PUBLISHED`，已发布永不修改。
- JSONL 默认 all-or-nothing：完整预检后一次事务创建 Draft Version；错误不产生半成品。
- 每行一个 Test Case；UTF-8、无 BOM 建议；空行忽略但保留物理行号用于错误。
- 输入/期望输出允许 JSON value；metadata 为受限 JSON object；tags 大小写保留但按规范值去重。
- version number 在 Dataset 内单调递增，由数据库锁/唯一约束分配。
- 复制 Dataset 创建新 Dataset 和基于源已发布版本的 v1，审计保留 source ID 摘要。
- 默认上限：10,000 cases、50 MiB 文件、1 MiB/行；具体可配置但服务端硬上限必须存在。
