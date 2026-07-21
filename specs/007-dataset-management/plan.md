# Dataset Management 技术计划

模块 `dataset` 包含 Dataset aggregate、Version、TestCase、JSONL parser 和 REST；通过 authorization/audit ports 协作。MySQL 8.0+ InnoDB 事务保证 version 发布与 import 原子性，大 payload 可沿 ContentStore 端口但 v0.1 首先限制大小。

API 草案：Dataset CRUD/archive/copy、version create/publish、JSONL import/export。导入采用流式 parse + bounded validation report + staging command，错误条数达到上限后继续计数但不保留无限详情。

TDD：create → new version → immutable published → invalid import zero commit → valid import → round-trip export → concurrent publish → used-version protection → authorization/audit。回滚禁用 routes；迁移向前修复。
