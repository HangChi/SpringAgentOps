# React Trace Console Implementation Plan

> **For agentic workers:** Execute inline with `superpowers:executing-plans`; the user explicitly forbids subagents and new branches. Every behavior task follows RED → GREEN → refactor.

**Goal:** Build the 006 Trace Console so developers can filter traces, correlate an execution tree with a shared-time waterfall, inspect spans, and fetch captured content only on demand.

**Architecture:** A standalone `frontend` Vite application consumes generated TypeScript declarations from the 005 OpenAPI contract through one typed API adapter. URL search parameters own list filters; the detail hash owns selected Span. TanStack Query owns ephemeral server state, while virtualized flat rows keep large Trace details bounded.

**Tech Stack:** React 19.2, TypeScript 5.9 (required by openapi-typescript 7), Vite 8, TanStack Query 5, TanStack Virtual 3, React Router 7, openapi-typescript/openapi-fetch, Vitest, Testing Library, MSW, axe-core, Playwright.

## Global Constraints

- Routes: `/projects/:projectId/traces` and `/projects/:projectId/traces/:traceId#span=:spanId`.
- Filters are shareable URL state; cursor and Content never use persistent browser storage.
- Initial list/detail requests never fetch Content.
- Flat virtualization must handle 1000 spans without recursive DOM rendering.
- Selection, filters, retry, expansion, and Content controls require keyboard access and visible focus.
- Motion is limited to selection synchronization under 150 ms and disabled by `prefers-reduced-motion`.
- React renders untrusted values as text; no raw HTML, stack logging, analytics, API-key storage, or query persistence.

## Visual System

- Palette: Signal Navy `#122033`, Slate `#33465F`, Cloud `#F4F7FA`, Pulse Cyan `#2B8CBE`, Fault Coral `#D85C5C`, Cost Amber `#C48A21`.
- Type: Instrument Sans for interface copy; IBM Plex Mono for identifiers, time, tokens, cost, and attributes.
- Layout: list is a dense command surface over a semantic table; detail is a two-column tree/waterfall field with a right inspector, collapsing to a full-screen inspector drawer on narrow screens.
- Signature: a single shared time spine crosses tree and waterfall selection, highlighting the selected interval and ancestor path without hiding surrounding spans.

```text
LIST
┌ project / traces ─────────────── live window ┐
│ filters: time status service agent model tool │
├ time ─ service ─ agent ─ status ─ latency ───┤
│ rows / empty / actionable failure             │
└────────────────────────────── load next page ─┘

DETAIL
┌ trace summary ────────────────────────────────┐
├ flat execution tree ┬ shared ruler/waterfall ┬ inspector ┐
│ selected ancestors  │ selected time interval │ metadata  │
└─────────────────────┴────────────────────────┴───────────┘
```

## Task 1: Frontend and Contract Baseline

- Create Vite/TypeScript/Vitest/Playwright configuration and pinned `package.json`.
- Generate `src/shared/api/schema.d.ts` from `specs/005-trace-query-api/contracts/trace-query.openapi.yaml`.
- Add the typed `TraceApi` boundary and contract tests proving all three 005 operations exist.
- Add MSW fixtures and test setup without persistent Query caching.

## Task 2: Trace List Vertical Slice

- Write failing component tests for loading, unfiltered/filtered empty guidance, results, filter URL restoration, cursor append, unauthorized, rate-limit, and retryable errors.
- Implement semantic filters/table, status icon+text, UTC display, token/cost columns, URL replacement, and cursor-only in-memory pagination.
- Prove components never build REST URLs or touch local/session storage.

## Task 3: Detail, Shared Timeline, and Inspector

- Write failing tests for deterministic flat-tree projection, orphan/cycle diagnostics, common time scale, hash-selected row, tree/waterfall synchronization, keyboard movement, and inspector fields.
- Implement non-recursive flattening, virtual rows, shared scale math, synchronized focus/scroll, ancestor highlighting, and responsive inspector drawer.
- Add a 1000-span structural/performance fixture asserting bounded rendered rows and interaction budget.

## Task 4: On-demand Content and Privacy

- Write failing tests for NOT_CAPTURED, AVAILABLE loading/value/empty, EXPIRED, DELETED, fetch errors, retry, and disposal on detail unmount.
- Implement disabled queries that enable only after explicit expansion, short garbage-collection lifetime, no persistence, safe text/JSON rendering, and an explicit sensitive-copy warning.
- Assert no initial Content request and no stack/content/API key in console or storage.

## Task 5: Accessibility, E2E, and Delivery

- Run axe-core component checks, keyboard flows, reduced-motion assertions, and contrast/token tests.
- Add Playwright routes with deterministic browser fixtures for list → filter → detail → failed Tool → Content, responsive drawer, visual screenshots, and storage inspection.
- Add frontend CI, update 006 spec/tasks/traceability/readiness/quickstart and repository indexes.
- Run `pnpm test`, `pnpm build`, Playwright, contract validation, and the full Maven reactor; inspect the final UI screenshots before committing.
