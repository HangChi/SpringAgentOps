# Trace Query API TDD Tasks

- [ ] T001 关闭 OQ-003 的入口依赖或批准 authorizer fake 范围，定义 OpenAPI。
- [ ] T010 RED→GREEN：空列表、默认窗口、Project scope。
- [ ] T020 RED→GREEN：每个过滤器与组合过滤。
- [ ] T030 RED→GREEN：稳定 cursor、篡改/跨过滤拒绝。
- [ ] T040 RED→GREEN：详情 flat spans、确定排序、orphan。
- [ ] T050 RED→GREEN：Content 四状态与空值区分。
- [ ] T060 RED→GREEN：跨 Project IDOR、404 不泄露。
- [ ] T070 query count、索引/EXPLAIN 与 P95 基准。
- [ ] T080 OpenAPI lint、generated client smoke、Quick Start。
