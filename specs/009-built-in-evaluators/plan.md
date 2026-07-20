# Built-in Evaluators 技术计划

`evaluation` 模块公开 `Evaluator` SPI 与 versioned registry；每个内置实现是无状态 deep module。配置先经 JSON Schema/typed validator 编译为 immutable plan，再执行。结果 details 使用 bounded structured values。

TDD 逐类 tracer bullet：Exact → Contains → Regex safety → JSON Schema → Tool Called → Tool Sequence → latency → token → cost → registry/disable/order independence。共享 golden fixtures 和 property tests，不 mock evaluator 内部。

升级 evaluator semantics 必须提升 evaluator version；历史结果保留原 version/config digest。回滚 registry 指向上一版本，不重写历史。
