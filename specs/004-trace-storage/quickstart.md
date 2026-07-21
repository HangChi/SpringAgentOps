# Trace Storage Quick Start（规格预览）

使用 Testcontainers MySQL 8.0 启动全部 Flyway migrations，以内存 ContentStore 写入 001 valid fixture 两次，预期首次 ACCEPTED、第二次 DUPLICATE；改变同一 Span 后预期 SPAN_CONFLICT。验证列表/详情查询计划命中 Project/时间复合索引，随后执行有界 retention clock，确认 Trace/content 分批删除且 evaluation summary probe 保留。
