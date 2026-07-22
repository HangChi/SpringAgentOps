# Trace Query API TDD Tasks

- [x] T001 关闭 OQ-003 的入口依赖或批准 authorizer fake 范围，定义 OpenAPI。生产默认拒绝；fake 仅限测试。
- [x] T010 RED→GREEN：空列表、默认 24h/最大 30d 窗口、Project scope。
- [x] T020 RED→GREEN：状态、环境、服务、Agent、模型、Tool、耗时、Trace ID 与组合过滤。
- [x] T030 RED→GREEN：稳定签名 cursor、篡改/跨过滤拒绝。
- [x] T040 RED→GREEN：详情 flat spans、确定排序、缺失 parent、自引用/循环 orphan。
- [x] T050 RED→GREEN：Content 五个公开状态、空值、暂存与对象缺失。
- [x] T060 RED→GREEN：跨 Project IDOR、缺失 principal、统一 404 不泄露。
- [x] T070 query count、V2→V3 回填、索引 EXPLAIN 与 1000 Trace 本地 P95 基准。
- [x] T080 OpenAPI 3.1.1 校验、generated Java client smoke、Quick Start。
