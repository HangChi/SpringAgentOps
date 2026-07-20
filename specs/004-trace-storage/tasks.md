# Trace Storage TDD Tasks

- [ ] T001 批准 ADR-0003/0004、分区与 content 原子性方案。
- [ ] T010 RED→GREEN：全新 PostgreSQL migration 与首次写入。
- [ ] T020 RED→GREEN：相同 digest duplicate 和 50-way 并发收敛。
- [ ] T030 RED→GREEN：different digest conflict 不覆盖。
- [ ] T040 RED→GREEN：乱序 parent、迟到 Span、completion 单向。
- [ ] T050 RED→GREEN：Content stage/finalize/事务故障补偿。
- [ ] T060 RED→GREEN：跨 Project 负向测试与 repository signature 架构测试。
- [ ] T070 RED→GREEN：request idempotency reserve/complete/recovery。
- [ ] T080 RED→GREEN：partition routing、索引与 migration upgrade test。
- [ ] T090 RED→GREEN：retention、object delete retry、evaluation summary 保留。
- [ ] T100 负载/故障测试、文档、追踪和 Quick Start。
