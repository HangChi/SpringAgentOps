# Trace Ingestion TDD Tasks

- [ ] T001 批准模块端口、digest/事务语义与 ADR-0001。
- [ ] T010 RED→GREEN：无/错 API Key 返回 schema-valid 401，零写入。
- [ ] T020 RED→GREEN：有效 001 fixture 经脱敏写入并返回 202。
- [ ] T030 RED→GREEN：外壳/Schema/版本错误返回 400，零 item 提交。
- [ ] T040 RED→GREEN：单 item 失败返回 207，其他 item 提交。
- [ ] T050 RED→GREEN：same key/body replay 与并发收敛。
- [ ] T060 RED→GREEN：same key/different body 返回 409。
- [ ] T070 RED→GREEN：客户端未脱敏 secret 在 write 前被替换。
- [ ] T080 RED→GREEN：compressed/decompressed/depth 限制和 413。
- [ ] T090 RED→GREEN：429/Retry-After、503 policy failure 与安全日志。
- [ ] T100 Spring Modulith/ArchUnit 禁止跨模块 Repository。
- [ ] T110 001 provider contract、负向 vectors、故障注入与 Quick Start。
