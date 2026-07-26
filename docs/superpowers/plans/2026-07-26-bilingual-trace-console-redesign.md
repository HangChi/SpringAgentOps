# Bilingual Trace Console Redesign Implementation Plan

> **For agentic workers:** Execute this plan inline. The user explicitly requested no test execution.

**Goal:** Add English and Simplified Chinese support and reshape the Trace Console into a modern signal
workbench without changing its API or investigation behavior.

**Architecture:** A small React context owns locale selection, persistence, translation, and formatting.
Existing pages consume that context directly. One token-driven stylesheet defines the shared application
shell, responsive surfaces, telemetry timeline, and mobile inspector.

**Tech Stack:** React 19, TypeScript, React Router, TanStack Query, CSS, Vite

## Global Constraints

- Do not add a runtime dependency.
- Preserve all API paths, query parameters, content privacy behavior, and trace navigation.
- Support `en` and `zh-CN`.
- Persist a locale only after the user explicitly switches it.
- Preserve keyboard focus, semantic landmarks, tree behavior, and reduced-motion support.
- Do not execute unit, browser, visual-regression, or accessibility tests.

---

### Task 1: Locale foundation

**Files:**

- Create: `frontend/src/shared/i18n/I18nProvider.tsx`

**Interfaces:**

- Produces: `Locale`, `MessageKey`, `I18nProvider`, and `useI18n()`.
- `useI18n()` returns `locale`, `setLocale`, `t`, `formatDate`, and `formatNumber`.

- [ ] Add typed English and Simplified Chinese catalogs for all current interface copy.
- [ ] Detect saved or browser locale and synchronize `document.documentElement.lang`.
- [ ] Store `springagentops.locale` only when `setLocale` is called.
- [ ] Support `{name}` placeholder interpolation without HTML rendering.

### Task 2: Bilingual application and pages

**Files:**

- Modify: `frontend/src/app/App.tsx`
- Modify: `frontend/src/features/trace-list/TraceListPage.tsx`
- Modify: `frontend/src/features/trace-detail/TraceDetailPage.tsx`
- Modify: `frontend/src/features/trace-detail/ContentSlotPanel.tsx`
- Modify: `frontend/src/shared/ui/QueryError.tsx`

**Interfaces:**

- Consumes: `useI18n()` from Task 1.
- Produces: localized visible copy, labels, placeholders, empty/error states, status labels, and formatting.

- [ ] Wrap the application in `I18nProvider` and add the segmented language control.
- [ ] Translate the masthead, trace filters, results, pagination, and empty/loading states.
- [ ] Translate trace detail navigation, summary, execution tree, inspector, and diagnostic states.
- [ ] Translate lazy content states, copy confirmation, and query recovery guidance.
- [ ] Keep machine identifiers and API values stable.

### Task 3: Signal workbench visual system

**Files:**

- Modify: `frontend/src/styles.css`

**Interfaces:**

- Consumes: existing semantic class names plus masthead pulse and locale-control classes from Task 2.
- Produces: responsive desktop and mobile presentation.

- [ ] Replace the legacy dark hero with a compact ink masthead and telemetry pulse.
- [ ] Introduce the canvas, ink, signal violet, cyan, amber, and rose token system.
- [ ] Restyle filters, results, timeline, inspector, loading, error, and empty states.
- [ ] Preserve visible focus, responsive tables, mobile inspector sheet, and reduced motion.

### Task 4: Build, review, and delivery

**Files:**

- Review all modified frontend and design documentation files.

- [ ] Run the production frontend build only; do not run tests.
- [ ] Inspect the Git diff for secrets, accidental generated files, and unrelated changes.
- [ ] Stage all current repository changes.
- [ ] Commit the complete change set with an imperative message.
- [ ] Push the current branch to its configured remote.
