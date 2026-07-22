# Trace Storage TDD Tasks

- [x] T001 批准 ADR-0003/0004、普通 InnoDB 表与 content 原子性方案。
- [x] T010 RED→GREEN：全新 MySQL 8.0+ migration 与首次写入。
- [x] T020 RED→GREEN：相同 digest duplicate 和 50-way 并发收敛。
- [x] T030 RED→GREEN：different digest conflict 不覆盖。
- [x] T040 RED→GREEN：乱序 parent、迟到 Span、completion 单向。
- [x] T050 RED→GREEN：Content stage/finalize/事务故障补偿。
- [x] T060 RED→GREEN：跨 Project 负向测试与 repository signature 架构测试。
- [x] T070 RED→GREEN：request idempotency reserve/complete/recovery。
- [x] T080 RED→GREEN：Project/时间复合索引 query plan、有界 retention 与 migration upgrade test。
- [x] T090 RED→GREEN：retention、object delete retry、evaluation summary 保留。
- [x] T100 负载/故障测试、文档、追踪和 Quick Start。
