# Built-in Evaluators 澄清

- Exact 默认 UTF-8 字符串逐 code point 相等；可选 trim/case-insensitive/JSON structural 均写入 config。
- Contains 默认 literal substring；空 expected 非法，避免所有结果自动通过。
- Regex 使用 RE2-compatible 语法；默认 full/partial 由配置显式声明，不接受 backreference/lookbehind。
- JSON Schema Draft 2020-12，最多返回 20 个失败 path，其余以 count 汇总。
- Tool Called 支持 name + min/max count；Tool Sequence 默认要求相对顺序，可配置 `allowInterleaving=false` 要求连续。
- Token 默认为 input+output total，可明确选择维度；cost 使用同 currency，无法换汇时 ERROR。
- latency 使用毫秒整数，`actual <= maximum` 为 PASS。
- score 对布尔 evaluator 为 PASS=1、FAIL=0、ERROR=null；reason code 稳定，message 可本地化但不用于机器判断。
