# Trace Query API Quick Start（规格预览）

先写入 004 fixture，再以已授权 Project principal 查询最近 24 小时列表，沿 `nextCursor` 翻页，打开详情并单独请求一个 Content。验证列表响应不含 `value`，未采集与空内容显示为不同 state。
