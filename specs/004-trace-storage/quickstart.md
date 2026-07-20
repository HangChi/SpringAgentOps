# Trace Storage Quick Start（规格预览）

使用 Testcontainers PostgreSQL 启动全部 Flyway migrations，以内存 ContentStore 写入 001 valid fixture 两次，预期首次 ACCEPTED、第二次 DUPLICATE；改变同一 Span 后预期 SPAN_CONFLICT。随后执行 retention clock，确认 Trace/content 删除而 evaluation summary probe 保留。
