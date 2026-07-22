# React Trace Console Quick Start

前端位于 `frontend/`，需要 Node.js 22 与 pnpm 11.9：

```bash
cd frontend
pnpm install --frozen-lockfile
pnpm generate:api
pnpm dev
```

浏览器打开 `http://127.0.0.1:4173/projects/<projectId>/traces`。开发服务器将 `/api/v1` 请求发送到同源的 005 Trace Query API；列表和详情不预取 Content，只有用户展开具体 slot 时才请求内容。

完整本地 Gate：

```bash
pnpm test
pnpm build
pnpm check:bundle
pnpm exec playwright install chromium-headless-shell
pnpm test:e2e
```

Vitest 覆盖 URL 过滤、cursor、错误恢复、树/瀑布同步、1000 Span、内容生命周期与隐私边界；Playwright 覆盖桌面/移动主路径、reduced-motion 和视觉回归。
