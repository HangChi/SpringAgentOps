# SpringAgentOps Console Completion Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. The user explicitly prohibited subagents and new branches. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver a bilingual, project-centered console whose Overview, Dataset, Evaluation, Baseline, Quality Gate, GitHub, Project, API Key, security-policy, retention, and audit pages perform real authorized backend operations.

**Architecture:** Keep existing domain APIs and add only missing Project-scope, aggregate, list, and governance endpoints. Public resources use `project-alpha`-style slugs while security services resolve them to internal UUIDs. The React console uses a shared project shell, feature-local typed clients, TanStack Query, route-level lazy loading, and small shared UI primitives.

**Tech Stack:** Java 21, Spring Boot 3.5, Spring MVC/Security/JDBC, Flyway, MySQL 8.4, JUnit 5, Testcontainers, React 19, TypeScript 5.9, React Router 7, TanStack Query 5, openapi-fetch/openapi-typescript, Vitest, Testing Library, MSW, Playwright, axe-core, CSS.

## Global Constraints

- Work in the current checkout; do not create or switch branches or worktrees.
- Do not use subagents.
- Follow red-green-refactor: every behavior change begins with a focused failing test.
- Preserve existing `/projects/project-alpha/<resource>` URLs and data.
- Local mode remains login-free and resolves `local-quickstart` to OWNER.
- Existing production OIDC behavior must not be weakened.
- Do not add a frontend component framework.
- All new user-facing copy must have English and Simplified Chinese translations.
- Never expose API keys, GitHub secrets/private keys/tokens, policy source values, or other secrets in logs, Problem Details, audit payloads, browser storage, or historical UI state.
- All collection endpoints must be Project-scoped and bounded.
- Database changes must be forward-only Flyway migrations and must not delete existing data.
- Every task ends with focused tests and an intentional commit containing only that task.

## File Structure

Backend additions are grouped by owning domain:

- `security/ProjectSlugDirectory.java` and `security/internal/JdbcProjectSlugDirectory.java`: public slug ↔ internal UUID lookup.
- `security/ProjectPrincipalResolver.java`: resolve an authenticated user and slug to an authorized control-plane principal.
- `security/LocalProjectBootstrap.java`: idempotently create/link the local Project, OWNER, Environment, and disabled capture policy.
- `overview/`: bounded Dashboard read model and controller.
- Existing `dataset/`, `evaluation/`, and `github/`: add only missing list/query methods to their current application services/controllers.
- `security/ProjectControlPlaneController.java`, `ApiKeyController.java`, `SecurityPolicyController.java`, and `AuditController.java`: Project governance HTTP boundaries.
- `security/AuditQuery.java`, `RetentionPolicyManagement.java`, and JDBC adapters: read-only audit and retention management.

Frontend additions are feature-local:

- `app/ProjectShell.tsx`, `app/routes.tsx`, and `app/project-context.tsx`: shell, navigation, lazy routes, and slug context.
- `features/<feature>/`: page, API client, model helpers, and tests for one domain.
- `shared/api/problem.ts`: uniform Problem Details parsing.
- `shared/ui/`: accessible dialog, field, table, status, pagination, empty, and notice primitives.
- `shared/api/generated/`: one generated TypeScript schema per OpenAPI contract.

---

### Task 1: Project slug scope and idempotent local bootstrap

**Files:**
- Create: `backend/src/main/resources/db/migration/V12__project_slug_directory.sql`
- Create: `backend/src/main/java/io/springagentops/security/ProjectSlugDirectory.java`
- Create: `backend/src/main/java/io/springagentops/security/ProjectPrincipalResolver.java`
- Create: `backend/src/main/java/io/springagentops/security/internal/JdbcProjectSlugDirectory.java`
- Create: `backend/src/main/java/io/springagentops/security/LocalProjectBootstrap.java`
- Modify: `backend/src/main/java/io/springagentops/security/SecurityModuleConfiguration.java`
- Modify: `backend/src/main/java/io/springagentops/security/ProjectAccessDecisions.java`
- Modify: `backend/src/main/java/io/springagentops/runtime/LocalWebConfiguration.java`
- Modify: `backend/src/main/java/io/springagentops/runtime/LocalRuntimeConfiguration.java`
- Test: `backend/src/test/java/io/springagentops/security/MysqlProjectSlugDirectoryIntegrationTest.java`
- Test: `backend/src/test/java/io/springagentops/runtime/LocalProjectBootstrapTest.java`

**Interfaces:**
- Produces: `ProjectSlugDirectory.resolve(String): Optional<UUID>` and `slug(UUID): Optional<String>`.
- Produces: `ProjectPrincipalResolver.resolve(Principal, String): ProjectPrincipal`.
- Produces: a local startup invariant that the configured slug is linked to one security Project.
- Produces: slug-aware authorization for Trace, Dataset, Evaluation, and GitHub resources.

- [x] **Step 1: Write failing slug-directory and bootstrap tests**

```java
@Test
void resolvesBothDirectionsWithoutChangingThePublicSlug() {
    UUID projectId = UUID.randomUUID();
    projects.insert(project(projectId), "local-quickstart");
    directory.link("project-alpha", projectId);

    assertThat(directory.resolve("project-alpha")).contains(projectId);
    assertThat(directory.slug(projectId)).contains("project-alpha");
}

@Test
void bootstrapIsIdempotentAndMakesLocalUserOwner() {
    bootstrap.run();
    bootstrap.run();

    UUID projectId = slugs.resolve("project-alpha").orElseThrow();
    assertThat(projects.role(projectId, "local-quickstart")).contains(ProjectRole.OWNER);
    assertThat(countProjectsNamed("SpringAgentOps Quick Start")).isOne();
}

@Test
void slugScopedDecisionsHonorMembershipAndArchivedState() {
    assertThat(decisions.allowed(localPrincipal, "project-alpha", ProjectPermission.DATA_MANAGE))
            .isTrue();
    archiveProject(slugs.resolve("project-alpha").orElseThrow());
    assertThat(decisions.allowed(localPrincipal, "project-alpha", ProjectPermission.DATA_MANAGE))
            .isFalse();
}
```

- [x] **Step 2: Run the focused backend tests and verify RED**

Run: `./mvnw -pl backend -Dtest=MysqlProjectSlugDirectoryIntegrationTest,LocalProjectBootstrapTest test`

Expected: compilation fails because `ProjectSlugDirectory` and `LocalProjectBootstrap` do not exist.

- [x] **Step 3: Add the migration and minimal resolver/bootstrap implementation**

Use a separate mapping table so existing `Project` records and public business-resource IDs do not
need rewriting:

```sql
CREATE TABLE security_project_slug (
    project_slug VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    project_id BINARY(16) NOT NULL,
    PRIMARY KEY (project_slug),
    CONSTRAINT uk_security_project_slug_project UNIQUE (project_id),
    CONSTRAINT fk_security_project_slug_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
```

Define the public boundary exactly:

```java
public interface ProjectSlugDirectory {
    Optional<UUID> resolve(String slug);
    Optional<String> slug(UUID projectId);
    void link(String slug, UUID projectId);
}
```

`LocalProjectBootstrap` validates `^[a-z0-9][a-z0-9-]{0,127}$`, looks up the configured slug, and
only calls `ProjectManagement.bootstrapProject("default", "SpringAgentOps Quick Start",
"local-quickstart")` plus `directory.link(projectSlug, project.id())` when absent. It then ensures the configured
Environment and a disabled capture policy exist. Bind `ProjectPrincipalResolver` by resolving the
slug, loading the user's role, and throwing `ProjectAccessDeniedException` on every absent or
mismatched boundary. Change `ProjectAccessDecisions` to resolve the public slug before membership
checks. Remove the local Trace/Dataset/Evaluation/GitHub authorizer overrides so local requests use
the same authorization policy as production; retain only local identity and Quick Start secret
wiring.

- [x] **Step 4: Run focused tests and the security module tests**

Run: `./mvnw -pl backend -Dtest=MysqlProjectSlugDirectoryIntegrationTest,LocalProjectBootstrapTest,LocalWebConfigurationTest,CrossProjectAuthorizationTest test`

Expected: PASS with one Project for repeated bootstrap and 404/denial for unknown slugs.

- [x] **Step 5: Commit the foundation**

```bash
git add backend/src/main/resources/db/migration/V12__project_slug_directory.sql backend/src/main/java/io/springagentops/security backend/src/main/java/io/springagentops/runtime backend/src/test/java/io/springagentops/security backend/src/test/java/io/springagentops/runtime
git commit -m "Add project slug control-plane scope"
```

### Task 2: Shared project shell, routing, typed API foundation, and UI primitives

**Files:**
- Create: `frontend/src/app/ProjectShell.tsx`
- Create: `frontend/src/app/routes.tsx`
- Create: `frontend/src/app/project-context.tsx`
- Create: `frontend/src/shared/api/problem.ts`
- Create: `frontend/src/shared/ui/Dialog.tsx`
- Create: `frontend/src/shared/ui/Field.tsx`
- Create: `frontend/src/shared/ui/DataTable.tsx`
- Create: `frontend/src/shared/ui/PageState.tsx`
- Create: `frontend/src/shared/ui/StatusBadge.tsx`
- Modify: `frontend/src/app/App.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`
- Test: `frontend/src/app/ProjectShell.test.tsx`
- Test: `frontend/src/shared/api/problem.test.ts`
- Test: `frontend/src/shared/ui/Dialog.test.tsx`

**Interfaces:**
- Produces: `useProject(): { projectSlug: string }`.
- Produces: `ApiProblem` and `readApiProblem(Response): Promise<ApiProblem>`.
- Produces: accessible shared UI primitives used by all later pages.

- [x] **Step 1: Write failing shell, Problem Details, and dialog tests**

```tsx
it("marks the current project navigation item and preserves the slug", async () => {
  renderAt("/projects/project-alpha/datasets", <ProjectShell />);
  expect(screen.getByRole("link", { name: "Datasets" })).toHaveAttribute("aria-current", "page");
  expect(screen.getByRole("link", { name: "Traces" })).toHaveAttribute(
    "href", "/projects/project-alpha/traces",
  );
});

it("returns request id and field violations from problem details", async () => {
  const problem = await readApiProblem(response(400, {
    code: "INVALID_REQUEST", message: "invalid", requestId: "req-7",
    fields: [{ path: "/name", message: "required" }],
  }));
  expect(problem).toMatchObject({ code: "INVALID_REQUEST", requestId: "req-7" });
  expect(problem.fields[0]).toEqual({ path: "/name", message: "required" });
});
```

- [x] **Step 2: Run the focused frontend tests and verify RED**

Run: `cd frontend && pnpm exec vitest run src/app/ProjectShell.test.tsx src/shared/api/problem.test.ts src/shared/ui/Dialog.test.tsx`

Expected: FAIL because the shell, parser, and dialog are absent.

- [x] **Step 3: Implement the shell and shared boundaries**

`ProjectShell` renders the existing masthead, grouped navigation, `<Outlet />`, skip link, and a
button-controlled mobile drawer. `project-context.tsx` reads `projectSlug` from React Router and
rejects an absent value. `routes.tsx` lazily imports feature pages. Until a later task supplies a
page, the route is omitted rather than rendering a fake placeholder.

Define the normalized error shape:

```ts
export type ApiProblem = {
  status: number;
  code: string;
  message: string;
  requestId?: string;
  fields: Array<{ path: string; message: string }>;
};
```

Dialogs use native `<dialog>` semantics or `role="dialog"`, trap focus while open, close on Escape,
restore focus to the trigger, and expose labelled title/description IDs. Add exact English and
Chinese navigation/error strings to `I18nProvider.tsx`.

- [x] **Step 4: Run focused tests, existing Trace tests, and build**

Run: `cd frontend && pnpm exec vitest run src/app src/shared src/features/trace-list src/features/trace-detail && pnpm run build`

Expected: PASS; existing Trace routes render inside `ProjectShell`; TypeScript build succeeds.

- [x] **Step 5: Commit the shell**

```bash
git add frontend/src/app frontend/src/shared frontend/src/styles.css
git commit -m "Add project console shell"
```

### Task 3: Real Project Overview dashboard

**Files:**
- Create: `specs/005-trace-query-api/contracts/project-overview.openapi.yaml`
- Create: `backend/src/main/java/io/springagentops/overview/ProjectOverview.java`
- Create: `backend/src/main/java/io/springagentops/overview/ProjectOverviewQuery.java`
- Create: `backend/src/main/java/io/springagentops/overview/JdbcProjectOverviewQuery.java`
- Create: `backend/src/main/java/io/springagentops/overview/ProjectOverviewController.java`
- Create: `backend/src/test/java/io/springagentops/overview/ProjectOverviewHttpTest.java`
- Create: `frontend/src/shared/api/generated/overview-schema.d.ts`
- Create: `frontend/src/features/overview/overview-api.ts`
- Create: `frontend/src/features/overview/OverviewPage.tsx`
- Create: `frontend/src/features/overview/OverviewPage.test.tsx`
- Modify: `frontend/package.json`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`

**Interfaces:**
- Produces: `GET /api/v1/projects/{projectSlug}/overview?window=PT24H`.
- Produces: `ProjectOverview` with Trace metrics, recent Runs, Baselines, active Gates, and GitHub status.

- [x] **Step 1: Write failing HTTP and page tests**

```java
@Test
void returnsBoundedProjectOverviewWithoutSecretFields() throws Exception {
    mvc.perform(get("/api/v1/projects/project-alpha/overview"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.window").value("PT24H"))
            .andExpect(jsonPath("$.traceMetrics.traceCount").isNumber())
            .andExpect(jsonPath("$.recentRuns").isArray())
            .andExpect(content().string(not(containsString("apiKey"))));
}
```

```tsx
it("shows 24-hour signals and links failed traces", async () => {
  server.use(http.get("*/overview", () => HttpResponse.json(overviewFixture)));
  renderOverview();
  expect(await screen.findByText("98.4%")).toBeVisible();
  expect(screen.getByRole("link", { name: "Inspect failed traces" })).toHaveAttribute(
    "href", expect.stringContaining("status=ERROR"),
  );
});
```

- [x] **Step 2: Run tests and verify RED**

Run: `./mvnw -pl backend -Dtest=ProjectOverviewHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/overview/OverviewPage.test.tsx`

Expected: backend 404 and missing frontend module.

- [x] **Step 3: Implement the bounded read model and page**

`JdbcProjectOverviewQuery` performs fixed aggregate SQL for a maximum 31-day requested window and
limits every recent collection to 10. It filters every query by the public Project slug. The
controller authorizes read access before querying. The OpenAPI schema uses decimal strings for cost
and nullable metrics where no sample exists.

The page renders five metric cards, recent Runs, current Baselines, active Gates, GitHub readiness,
and real route links. Add `generate:overview-api` to call `openapi-typescript` for this contract.

```java
public record ProjectOverview(
        Duration window,
        TraceMetrics traceMetrics,
        List<RecentRun> recentRuns,
        List<CurrentBaseline> baselines,
        List<ActiveGate> activeGates,
        GitHubStatus github) { }
```

- [x] **Step 4: Run contract, page, accessibility, and build checks**

Run: `./mvnw -pl backend -Dtest=ProjectOverviewHttpTest test`

Run: `cd frontend && pnpm run generate:overview-api && pnpm exec vitest run src/features/overview && pnpm run build`

Expected: PASS and generated schema has no diff after a second generation.

- [x] **Step 5: Commit the Overview slice**

```bash
git add specs/005-trace-query-api/contracts/project-overview.openapi.yaml backend/src/main/java/io/springagentops/overview backend/src/test/java/io/springagentops/overview frontend
git commit -m "Add project overview dashboard"
```

### Task 4: Dataset management and immutable version workflow

**Files:**
- Create: `frontend/src/shared/api/generated/dataset-schema.d.ts`
- Create: `frontend/src/features/datasets/dataset-api.ts`
- Create: `frontend/src/features/datasets/DatasetListPage.tsx`
- Create: `frontend/src/features/datasets/DatasetDetailPage.tsx`
- Create: `frontend/src/features/datasets/DatasetForm.tsx`
- Create: `frontend/src/features/datasets/DatasetCasesEditor.tsx`
- Create: `frontend/src/features/datasets/DatasetListPage.test.tsx`
- Create: `frontend/src/features/datasets/DatasetDetailPage.test.tsx`
- Modify: `frontend/package.json`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`
- Modify: `specs/007-dataset-management/contracts/dataset.openapi.yaml`
- Modify: `backend/src/main/java/io/springagentops/dataset/DatasetController.java`
- Modify: `backend/src/main/java/io/springagentops/dataset/DatasetManagement.java`
- Modify: `backend/src/main/java/io/springagentops/dataset/internal/JdbcDatasetManagement.java`
- Test: `backend/src/test/java/io/springagentops/dataset/DatasetConsoleWorkflowHttpTest.java`

**Interfaces:**
- Consumes: existing Dataset OpenAPI operations and `ApiProblem`.
- Produces: cursor-bounded Dataset list/search/status filtering plus typed create/update/archive/copy/import/replace/publish/export calls.

- [x] **Step 1: Write failing Dataset workflow and page tests**

```java
@Test
void datasetListAppliesServerFiltersAndReturnsABoundedCursorPage() throws Exception {
    seedDatasets("project-alpha", 3);
    mvc.perform(get("/api/v1/projects/project-alpha/datasets")
                    .param("query", "checkout").param("status", "ACTIVE").param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.nextCursor").isString());
}
```

```tsx
it("creates a dataset then navigates to its real detail route", async () => {
  server.use(createDatasetHandlers());
  const user = userEvent.setup();
  renderDatasets();
  await user.click(await screen.findByRole("button", { name: "Create dataset" }));
  await user.type(screen.getByLabelText("Name"), "Checkout regressions");
  await user.click(screen.getByRole("button", { name: "Create" }));
  expect(await screen.findByRole("heading", { name: "Checkout regressions" })).toBeVisible();
  expect(locationPath()).toMatch(/\/datasets\/[0-9a-f-]{36}$/);
});

it("keeps published versions read-only and exports JSONL", async () => {
  renderDatasetDetail(publishedDatasetFixture);
  expect(await screen.findByText("Published")).toBeVisible();
  expect(screen.queryByRole("button", { name: "Save cases" })).not.toBeInTheDocument();
  expect(screen.getByRole("link", { name: "Export JSONL" })).toHaveAttribute("download");
});
```

- [x] **Step 2: Run focused tests and verify RED**

Run: `cd frontend && pnpm exec vitest run src/features/datasets`

Expected: FAIL because Dataset clients and pages do not exist.

- [x] **Step 3: Implement the typed client and both pages**

Generate `dataset-schema.d.ts` from the existing contract. `dataset-api.ts` uses `openapi-fetch`,
sets `Idempotency-Key` with `crypto.randomUUID()` for import, sends JSONL with
`application/x-ndjson;version=1`, and turns non-2xx responses into `ApiProblem`.

Extend the Dataset list contract with `query`, `status`, `limit` (1–100), and opaque `cursor`.
Implement stable `(updated_at DESC, internal_id DESC)` paging in JDBC. The list stores filters and
cursor in the URL. Detail provides metadata, version selection, a line-oriented JSONL case editor
with parse feedback, publish confirmation, and Blob-based export without persisting content.

```ts
export const datasetKeys = {
  all: (projectSlug: string) => ["projects", projectSlug, "datasets"] as const,
  list: (projectSlug: string, filters: DatasetFilters) =>
    ["projects", projectSlug, "datasets", "list", filters] as const,
  detail: (projectSlug: string, datasetId: string) =>
    ["projects", projectSlug, "datasets", "detail", datasetId] as const,
};
```

- [x] **Step 4: Run Dataset backend/frontend tests and build**

Run: `./mvnw -pl backend -Dtest=DatasetConsoleWorkflowHttpTest,DatasetContractTest test`

Run: `cd frontend && pnpm run generate:dataset-api && pnpm exec vitest run src/features/datasets && pnpm run build`

Expected: PASS for create → import/edit → publish → export, and mutation invalidation refreshes list/detail.

- [x] **Step 5: Commit the Dataset slice**

```bash
git add backend/src/test/java/io/springagentops/dataset frontend specs/007-dataset-management/contracts/dataset.openapi.yaml
git commit -m "Add dataset management console"
```

### Task 5: Evaluation Suite and Run workflow

**Files:**
- Create: `frontend/src/shared/api/generated/evaluation-schema.d.ts`
- Create: `frontend/src/features/evaluation/evaluation-api.ts`
- Create: `frontend/src/features/evaluation/SuiteListPage.tsx`
- Create: `frontend/src/features/evaluation/SuiteDetailPage.tsx`
- Create: `frontend/src/features/evaluation/SuiteForm.tsx`
- Create: `frontend/src/features/evaluation/RunListPage.tsx`
- Create: `frontend/src/features/evaluation/RunDetailPage.tsx`
- Create: `frontend/src/features/evaluation/SuitePages.test.tsx`
- Create: `frontend/src/features/evaluation/RunPages.test.tsx`
- Modify: `frontend/package.json`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`
- Modify: `specs/008-evaluation-runner/contracts/evaluation-runner.openapi.yaml`
- Modify: `backend/src/main/java/io/springagentops/evaluation/EvaluationController.java`
- Modify: `backend/src/main/java/io/springagentops/evaluation/EvaluationManagement.java`
- Modify: `backend/src/main/java/io/springagentops/evaluation/internal/JdbcEvaluationManagement.java`
- Test: `backend/src/test/java/io/springagentops/evaluation/EvaluationConsoleListHttpTest.java`

**Interfaces:**
- Consumes: Evaluation Runner OpenAPI and Dataset published-version client.
- Produces: bounded Suite/Run lists, Suite CRUD, Run create/detail/cases/cancel, and `evaluationKeys`.

- [x] **Step 1: Write failing Suite form and Run polling tests**

```java
@Test
void runListFiltersBySuiteAndStatusAndReturnsABoundedPage() throws Exception {
    seedRuns("project-alpha", suiteId, 3);
    mvc.perform(get("/api/v1/projects/project-alpha/evaluation-runs")
                    .param("suiteId", suiteId.toString())
                    .param("status", "SUCCEEDED").param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.nextCursor").isString());
}
```

```tsx
it("creates a suite from a published dataset version and evaluator definitions", async () => {
  renderSuiteList();
  const user = userEvent.setup();
  await user.click(await screen.findByRole("button", { name: "Create suite" }));
  await user.selectOptions(screen.getByLabelText("Dataset version"), publishedVersionId);
  await user.type(screen.getByLabelText("Agent endpoint"), "http://agent:8090/evaluate");
  await user.click(screen.getByRole("button", { name: "Create" }));
  expect(await screen.findByText("Suite created")).toBeVisible();
});

it("polls an active run and stops after it completes", async () => {
  vi.useFakeTimers();
  const requests = installRunSequence("RUNNING", "SUCCEEDED");
  renderRunDetail();
  await vi.advanceTimersByTimeAsync(5000);
  await vi.advanceTimersByTimeAsync(30000);
  expect(requests()).toBe(2);
});
```

- [x] **Step 2: Run focused tests and verify RED**

Run: `cd frontend && pnpm exec vitest run src/features/evaluation`

Expected: FAIL because Suite/Run pages and polling model are absent.

- [x] **Step 3: Implement Suite and Run pages**

Generate the evaluation schema. Suite forms serialize evaluator definitions exactly as the
contract defines and only offer published Dataset Versions. Run creation sends a random
`Idempotency-Key`. Run detail uses TanStack Query `refetchInterval` returning `5000` only for
`PENDING` or `RUNNING`, otherwise `false`. Case rows link to `/traces/{traceId}` only when a Trace ID
exists. Cancel is enabled only for cancellable states.

Extend Suite and Run lists with opaque cursors and `limit` 1–100; Run lists also accept Suite and
status filters. JDBC ordering is `(updated_at DESC, internal_id DESC)` for Suites and
`(created_at DESC, internal_id DESC)` for Runs.

```ts
export function runRefetchInterval(query: { state: { data?: EvaluationRun } }): number | false {
  const status = query.state.data?.status;
  return status === "PENDING" || status === "RUNNING" ? 5000 : false;
}
```

- [x] **Step 4: Run Evaluation contracts, frontend tests, and build**

Run: `./mvnw -pl backend -Dtest=EvaluationContractTest,MysqlEvaluationRunnerIntegrationTest test`

Run: `cd frontend && pnpm run generate:evaluation-api && pnpm exec vitest run src/features/evaluation && pnpm run build`

Expected: PASS; polling stops at terminal state and on unmount.

- [x] **Step 5: Commit the Evaluation slice**

```bash
git add frontend specs/008-evaluation-runner/contracts/evaluation-runner.openapi.yaml
git commit -m "Add evaluation suite and run console"
```

### Task 6: Baseline and Comparison history

**Files:**
- Modify: `specs/010-baseline-comparison/contracts/baseline-comparison.openapi.yaml`
- Modify: `backend/src/main/java/io/springagentops/evaluation/BaselineComparisonManagement.java`
- Modify: `backend/src/main/java/io/springagentops/evaluation/BaselineComparisonController.java`
- Modify: `backend/src/main/java/io/springagentops/evaluation/internal/JdbcBaselineComparisonManagement.java`
- Test: `backend/src/test/java/io/springagentops/evaluation/BaselineComparisonConsoleHttpTest.java`
- Create: `frontend/src/shared/api/generated/comparison-schema.d.ts`
- Create: `frontend/src/features/comparisons/comparison-api.ts`
- Create: `frontend/src/features/comparisons/ComparisonListPage.tsx`
- Create: `frontend/src/features/comparisons/ComparisonDetailPage.tsx`
- Create: `frontend/src/features/comparisons/ComparisonPages.test.tsx`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`

**Interfaces:**
- Produces: `GET /api/v1/projects/{projectId}/evaluation-comparisons?limit=50&cursor={cursor}`.
- Produces: Baseline set/read UI and Comparison delta classification UI.

- [x] **Step 1: Write failing bounded-list and delta-rendering tests**

```java
@Test
void listsOnlyTheRequestedProjectsComparisonsWithABoundedLimit() throws Exception {
    seedComparison("project-alpha");
    seedComparison("project-beta");
    mvc.perform(get("/api/v1/projects/project-alpha/evaluation-comparisons").param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].projectId").value("project-alpha"));
}
```

```tsx
it("emphasizes regressions instead of rendering two disconnected reports", async () => {
  renderComparison(regressedComparisonFixture);
  expect(await screen.findByText("Regressed")).toHaveClass("status-regressed");
  expect(screen.getByText("+18.2% latency")).toBeVisible();
  expect(screen.getByRole("link", { name: /case checkout-timeout/i })).toBeVisible();
});
```

- [x] **Step 2: Run tests and verify RED**

Run: `./mvnw -pl backend -Dtest=BaselineComparisonConsoleHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/comparisons`

Expected: endpoint 405/404 and missing frontend modules.

- [x] **Step 3: Implement cursor list, Baseline controls, and Comparison pages**

Add a stable `(created_at DESC, internal_id DESC)` cursor with limit range 1–100. The controller
authorizes before querying. The list page can set Baseline by Suite/channel and create a Comparison
using a random idempotency key. Detail maps contract statuses to `Improved`, `Regressed`,
`Unchanged`, and `Not Comparable`, and renders signed deltas rather than separate metric cards.

```java
public record ComparisonPage(List<ComparisonSummary> items, String nextCursor) {
    public ComparisonPage {
        items = List.copyOf(items);
    }
}
```

- [x] **Step 4: Run backend/frontend tests and regenerate schema**

Run: `./mvnw -pl backend -Dtest=BaselineComparisonConsoleHttpTest,MysqlBaselineComparisonIntegrationTest,BaselineComparisonContractTest test`

Run: `cd frontend && pnpm run generate:comparison-api && pnpm exec vitest run src/features/comparisons && pnpm run build`

Expected: PASS with cross-Project rows excluded and stable next-cursor behavior.

- [x] **Step 5: Commit the Comparison slice**

```bash
git add specs/010-baseline-comparison backend/src/main/java/io/springagentops/evaluation backend/src/test/java/io/springagentops/evaluation frontend
git commit -m "Add baseline comparison console"
```

### Task 7: Quality Gate list, versions, activation, and evaluation

**Files:**
- Modify: `specs/011-quality-gate/contracts/quality-gate.openapi.yaml`
- Modify: `backend/src/main/java/io/springagentops/evaluation/QualityGateManagement.java`
- Modify: `backend/src/main/java/io/springagentops/evaluation/QualityGateController.java`
- Modify: `backend/src/main/java/io/springagentops/evaluation/internal/JdbcQualityGateManagement.java`
- Test: `backend/src/test/java/io/springagentops/evaluation/QualityGateConsoleHttpTest.java`
- Create: `frontend/src/shared/api/generated/quality-gate-schema.d.ts`
- Create: `frontend/src/features/quality-gates/quality-gate-api.ts`
- Create: `frontend/src/features/quality-gates/QualityGateListPage.tsx`
- Create: `frontend/src/features/quality-gates/QualityGateDetailPage.tsx`
- Create: `frontend/src/features/quality-gates/QualityGateForm.tsx`
- Create: `frontend/src/features/quality-gates/QualityGatePages.test.tsx`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`

**Interfaces:**
- Produces: bounded gate list, version list, and recent evaluation list endpoints.
- Produces: rule editor for every contract rule type.

- [x] **Step 1: Write failing list/version and rule-editor tests**

```java
@Test
void returnsGateSummariesVersionsAndRecentEvaluations() throws Exception {
    UUID gateId = seedGateWithTwoVersionsAndEvaluation("project-alpha");
    mvc.perform(get("/api/v1/projects/project-alpha/quality-gates"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(gateId.toString()));
    mvc.perform(get("/api/v1/projects/project-alpha/quality-gates/{id}/versions", gateId))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
}
```

```tsx
it("creates all supported rule kinds as a new inactive version", async () => {
  renderGateEditor();
  await addRule("Success rate drop", "0.02");
  await addRule("P95 latency increase", "0.10");
  await addRule("Regressed cases", "0");
  await saveGate();
  expect(lastGateRequest().rules).toHaveLength(3);
  expect(lastGateRequest().activate).toBe(false);
});
```

- [x] **Step 2: Run focused tests and verify RED**

Run: `./mvnw -pl backend -Dtest=QualityGateConsoleHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/quality-gates`

Expected: missing list operations and pages.

- [x] **Step 3: Implement list methods and versioned editor**

Add Project-scoped bounded queries ordered by update/evaluation time. Creating or updating writes an
inactive immutable version; activation remains a separate confirmed call. Render rule operands with
units, validate finite numeric bounds client-side and server-side, and display evaluation decisions
as PASSED, FAILED, or NOT_EVALUATED with per-rule reasons.

```java
List<GateSummary> list(String projectId, int limit, String cursor);
List<GateVersion> listVersions(String projectId, UUID gateId, int limit);
List<GateEvaluation> listEvaluations(String projectId, UUID gateId, int limit);
```

- [x] **Step 4: Run gate contracts, pages, and build**

Run: `./mvnw -pl backend -Dtest=QualityGateConsoleHttpTest,MysqlQualityGateIntegrationTest,QualityGateContractTest test`

Run: `cd frontend && pnpm run generate:quality-gate-api && pnpm exec vitest run src/features/quality-gates && pnpm run build`

Expected: PASS; editing never mutates an active version in place.

- [x] **Step 5: Commit the Quality Gate slice**

```bash
git add specs/011-quality-gate backend/src/main/java/io/springagentops/evaluation backend/src/test/java/io/springagentops/evaluation frontend
git commit -m "Add quality gate console"
```

### Task 8: GitHub integration status, bindings, and PR checks

**Files:**
- Modify: `specs/012-github-app/contracts/github-app.openapi.yaml`
- Modify: `backend/src/main/java/io/springagentops/github/GitHubRepositoryManagement.java`
- Modify: `backend/src/main/java/io/springagentops/github/GitHubRepositoryController.java`
- Modify: `backend/src/main/java/io/springagentops/github/PrCheckStore.java`
- Modify: `backend/src/main/java/io/springagentops/github/internal/JdbcGitHubRepositoryManagement.java`
- Modify: `backend/src/main/java/io/springagentops/github/internal/JdbcPrCheckStore.java`
- Create: `backend/src/main/java/io/springagentops/github/GitHubConsoleQuery.java`
- Create: `backend/src/main/java/io/springagentops/github/GitHubConsoleController.java`
- Test: `backend/src/test/java/io/springagentops/github/GitHubConsoleHttpTest.java`
- Create: `frontend/src/shared/api/generated/github-schema.d.ts`
- Create: `frontend/src/features/github/github-api.ts`
- Create: `frontend/src/features/github/GitHubIntegrationPage.tsx`
- Create: `frontend/src/features/github/GitHubIntegrationPage.test.tsx`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`

**Interfaces:**
- Produces: `GET /api/v1/projects/{projectId}/github/status`, `GET /api/v1/projects/{projectId}/github/installations`, `GET /api/v1/projects/{projectId}/github/repositories`, and `GET /api/v1/projects/{projectId}/github/checks`.
- Extends binding writes with Suite ID, Baseline channel, Gate ID, and enabled state through `PrCheckConfiguration`.

- [x] **Step 1: Write failing secret-free status and binding workflow tests**

```java
@Test
void consoleStatusShowsReadinessAndBindingsWithoutSecrets() throws Exception {
    seedInstallationAndBinding("project-alpha");
    mvc.perform(get("/api/v1/projects/project-alpha/github/status"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.appConfigured").value(true))
            .andExpect(content().string(not(containsString("privateKey"))))
            .andExpect(content().string(not(containsString("webhookSecret"))));
}
```

```tsx
it("binds a repository to suite, baseline channel, and gate", async () => {
  renderGitHubIntegration();
  await chooseRepository("springagentops/demo");
  await chooseSuite("Checkout suite");
  await chooseGate("PR regression gate");
  await userEvent.click(screen.getByRole("button", { name: "Bind repository" }));
  expect(lastBindingRequest()).toMatchObject({ baselineChannel: "main", enabled: true });
});
```

- [x] **Step 2: Run focused tests and verify RED**

Run: `./mvnw -pl backend -Dtest=GitHubConsoleHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/github`

Expected: status/list endpoints and page are absent.

- [x] **Step 3: Implement bounded console queries and page**

Return only IDs, host, repository owner/name/node ID, Installation ID, binding state/version,
non-secret readiness booleans, configuration references, and recent check summaries. Use existing
`PrCheckStore.saveConfiguration` for evaluation settings. Require `If-Match` for updates/unbinds and
surface 409 on stale versions. Never serialize provider credentials or token objects.

```java
public record GitHubConsoleStatus(
        boolean appConfigured,
        boolean webhookConfigured,
        List<InstallationSummary> installations,
        List<BindingSummary> bindings,
        List<CheckSummary> recentChecks) { }
```

- [x] **Step 4: Run GitHub security, contract, page, and build tests**

Run: `./mvnw -pl backend -Dtest=GitHubConsoleHttpTest,MysqlGitHubAppIntegrationTest,GitHubAppContractTest,PrCheckVerticalIntegrationTest test`

Run: `cd frontend && pnpm run generate:github-api && pnpm exec vitest run src/features/github && pnpm run build`

Expected: PASS with Project isolation and no secret canary in responses.

- [x] **Step 5: Commit the GitHub slice**

```bash
git add specs/012-github-app backend/src/main/java/io/springagentops/github backend/src/test/java/io/springagentops/github frontend
git commit -m "Add GitHub integration console"
```

### Task 9: Project and Environment settings API and page

**Files:**
- Create: `specs/014-security-hardening/contracts/security-control-plane.openapi.yaml`
- Create: `backend/src/main/java/io/springagentops/security/ProjectControlPlaneController.java`
- Modify: `backend/src/main/java/io/springagentops/security/ProjectRepository.java`
- Modify: `backend/src/main/java/io/springagentops/security/ProjectManagement.java`
- Modify: `backend/src/main/java/io/springagentops/security/internal/JdbcProjectRepository.java`
- Test: `backend/src/test/java/io/springagentops/security/ProjectControlPlaneHttpTest.java`
- Create: `frontend/src/shared/api/generated/security-schema.d.ts`
- Create: `frontend/src/features/settings/security-api.ts`
- Create: `frontend/src/features/settings/ProjectSettingsPage.tsx`
- Create: `frontend/src/features/settings/ProjectSettingsPage.test.tsx`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`

**Interfaces:**
- Produces: get/rename/archive Project and list/create/rename/archive Environment operations under `/api/v1/projects/{projectSlug}/settings`.
- Produces: `ProjectManagement.settings(ProjectPrincipal, String, int): ProjectSettingsView`.

- [x] **Step 1: Write failing authorization and settings tests**

```java
@Test
void ownerCanManageEnvironmentsButArchivedProjectRejectsNewWrites() throws Exception {
    mvc.perform(post("/api/v1/projects/project-alpha/settings/environments")
                    .contentType(APPLICATION_JSON).content("{\"name\":\"staging\"}"))
            .andExpect(status().isCreated());
    archiveProject("project-alpha");
    mvc.perform(post("/api/v1/projects/project-alpha/settings/environments")
                    .contentType(APPLICATION_JSON).content("{\"name\":\"production\"}"))
            .andExpect(status().isForbidden());
}
```

```tsx
it("renames an environment and confirms project archival", async () => {
  renderProjectSettings();
  await renameEnvironment("development", "local-development");
  await userEvent.click(screen.getByRole("button", { name: "Archive project" }));
  expect(screen.getByRole("dialog", { name: "Archive project" })).toBeVisible();
});
```

- [x] **Step 2: Run focused tests and verify RED**

Run: `./mvnw -pl backend -Dtest=ProjectControlPlaneHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/settings/ProjectSettingsPage.test.tsx`

Expected: endpoints and page are absent.

- [x] **Step 3: Implement Project/Environment contract and page**

Resolve slug to `ProjectPrincipal` in the controller, then call existing `ProjectManagement`
authorization. Add `ProjectRepository.listEnvironments(UUID)` ordered by creation time. Treat slug
as immutable display data. Require current `version` for rename/archive and return 409 for stale
updates. The page hides no read data but disables controls according to returned capabilities.

Environment results are hard-limited to 100 because the current domain has no bulk environment
workflow.

```java
@GetMapping("/settings")
ProjectSettingsView settings(@PathVariable String projectSlug, Principal principal) {
    ProjectPrincipal actor = principals.resolve(principal, projectSlug);
    return projects.settings(actor, projectSlug, 100);
}
```

- [x] **Step 4: Run security and page tests**

Run: `./mvnw -pl backend -Dtest=ProjectControlPlaneHttpTest,ProjectManagementTest,CrossProjectAuthorizationTest test`

Run: `cd frontend && pnpm run generate:security-api && pnpm exec vitest run src/features/settings/ProjectSettingsPage.test.tsx && pnpm run build`

Expected: PASS; archived state is visible and writes are rejected server-side.

- [x] **Step 5: Commit Project settings**

```bash
git add specs/014-security-hardening/contracts/security-control-plane.openapi.yaml backend/src/main/java/io/springagentops/security backend/src/test/java/io/springagentops/security frontend
git commit -m "Add project governance settings"
```

### Task 10: Database API Key lifecycle and composite ingestion authentication

**Files:**
- Modify: `specs/014-security-hardening/contracts/security-control-plane.openapi.yaml`
- Modify: `backend/src/main/java/io/springagentops/security/ApiKeyRepository.java`
- Modify: `backend/src/main/java/io/springagentops/security/ApiKeyService.java`
- Modify: `backend/src/main/java/io/springagentops/security/internal/JdbcApiKeyRepository.java`
- Modify: `backend/src/main/java/io/springagentops/security/ApiKeyProjectAuthenticator.java`
- Create: `backend/src/main/java/io/springagentops/security/CompositeProjectKeyAuthenticator.java`
- Create: `backend/src/main/java/io/springagentops/security/ApiKeyController.java`
- Modify: `backend/src/main/java/io/springagentops/security/SecurityModuleConfiguration.java`
- Modify: `backend/src/main/java/io/springagentops/runtime/LocalRuntimeConfiguration.java`
- Test: `backend/src/test/java/io/springagentops/security/ApiKeyControlPlaneHttpTest.java`
- Test: `backend/src/test/java/io/springagentops/ingestion/ManagedApiKeyIngestionHttpTest.java`
- Create: `frontend/src/features/settings/ApiKeysPage.tsx`
- Create: `frontend/src/features/settings/OneTimeApiKeyDialog.tsx`
- Create: `frontend/src/features/settings/ApiKeysPage.test.tsx`
- Modify: `frontend/src/features/settings/security-api.ts`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`

**Interfaces:**
- Produces: list/create/rotate/revoke key operations.
- Produces: `CompositeProjectKeyAuthenticator` returning public Project slugs for both Quick Start and managed keys.

- [x] **Step 1: Write failing show-once and real-ingestion tests**

```java
@Test
void createReturnsRawKeyOnceButListReturnsMetadataOnly() throws Exception {
    String created = mvc.perform(post("/api/v1/projects/project-alpha/settings/api-keys")
                    .contentType(APPLICATION_JSON).content("{\"label\":\"checkout-agent\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.value").value(startsWith("saops_")))
            .andReturn().getResponse().getContentAsString();
    mvc.perform(get("/api/v1/projects/project-alpha/settings/api-keys"))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString(readValue(created)))));
}

@Test
void managedKeyIngestsIntoThePublicSlug() throws Exception {
    String raw = createManagedKey("project-alpha");
    mvc.perform(validTraceBatch().header("X-SpringAgentOps-Api-Key", raw))
            .andExpect(status().isOk());
    assertThat(traceStore.findProject(externalTraceId())).isEqualTo("project-alpha");
}
```

- [x] **Step 2: Run focused tests and verify RED**

Run: `./mvnw -pl backend -Dtest=ApiKeyControlPlaneHttpTest,ManagedApiKeyIngestionHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/settings/ApiKeysPage.test.tsx`

Expected: missing endpoints/list method and managed-key ingestion cannot map UUID to slug.

- [x] **Step 3: Implement metadata list, lifecycle endpoints, and composite auth**

Add `ApiKeyRepository.list(UUID projectId, int limit, String cursor)` and expose `StoredApiKey` metadata without salt, hash,
pepper reference, or raw value. Controller resolves OWNER, creates/rotates/revokes, and marks all
responses `Cache-Control: no-store`. `ApiKeyProjectAuthenticator` maps authenticated UUID through
`ProjectSlugDirectory.slug`. `CompositeProjectKeyAuthenticator` tries the constant-time local key
boundary and managed-key authenticator without logging candidates.

`OneTimeApiKeyDialog` accepts the raw value as state, offers explicit copy, and invokes `onDismiss`
that sets the parent state to `null`. It never writes storage or URL state.

```java
public final class CompositeProjectKeyAuthenticator implements ProjectKeyAuthenticator {
    private final List<ProjectKeyAuthenticator> delegates;

    @Override
    public Optional<AuthenticatedProject> authenticate(String candidate) {
        return delegates.stream().map(value -> value.authenticate(candidate))
                .flatMap(Optional::stream).findFirst();
    }
}
```

- [x] **Step 4: Run security, ingestion, frontend, and secret-canary tests**

Run: `./mvnw -pl backend -Dtest=ApiKeyControlPlaneHttpTest,ManagedApiKeyIngestionHttpTest,ApiKeyServiceTest,AuthenticationIngestionHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/settings/ApiKeysPage.test.tsx && pnpm run build`

Expected: PASS; list and subsequent GET responses contain no raw key or secret fields.

- [x] **Step 5: Commit API Key management**

```bash
git add specs/014-security-hardening backend/src/main/java/io/springagentops/security backend/src/main/java/io/springagentops/runtime backend/src/test/java/io/springagentops/security backend/src/test/java/io/springagentops/ingestion frontend
git commit -m "Add managed API key console"
```

### Task 11: Capture policy, retention, and append-only audit console

**Files:**
- Modify: `specs/014-security-hardening/contracts/security-control-plane.openapi.yaml`
- Modify: `backend/src/main/java/io/springagentops/security/CapturePolicyRepository.java`
- Modify: `backend/src/main/java/io/springagentops/security/CapturePolicyService.java`
- Modify: `backend/src/main/java/io/springagentops/security/internal/JdbcCapturePolicyRepository.java`
- Create: `backend/src/main/java/io/springagentops/security/SecurityPolicyController.java`
- Create: `backend/src/main/java/io/springagentops/security/RetentionPolicyManagement.java`
- Create: `backend/src/main/java/io/springagentops/security/internal/JdbcRetentionPolicyManagement.java`
- Create: `backend/src/main/java/io/springagentops/security/AuditQuery.java`
- Create: `backend/src/main/java/io/springagentops/security/internal/JdbcAuditQuery.java`
- Create: `backend/src/main/java/io/springagentops/security/AuditController.java`
- Modify: `backend/src/main/java/io/springagentops/security/SecurityModuleConfiguration.java`
- Modify: `backend/src/main/java/io/springagentops/runtime/LocalRuntimeConfiguration.java`
- Test: `backend/src/test/java/io/springagentops/security/SecurityPolicyControlPlaneHttpTest.java`
- Test: `backend/src/test/java/io/springagentops/security/AuditQueryHttpTest.java`
- Create: `frontend/src/features/settings/SecurityPolicyPage.tsx`
- Create: `frontend/src/features/settings/AuditLogPage.tsx`
- Create: `frontend/src/features/settings/SecurityPolicyPage.test.tsx`
- Create: `frontend/src/features/settings/AuditLogPage.test.tsx`
- Modify: `frontend/src/features/settings/security-api.ts`
- Modify: `frontend/src/app/routes.tsx`
- Modify: `frontend/src/shared/i18n/I18nProvider.tsx`
- Modify: `frontend/src/styles.css`

**Interfaces:**
- Produces: current/history/publish capture policy operations.
- Produces: get/update retention policy and recent-run queries.
- Produces: read-only cursor audit query; no audit mutation route.

- [x] **Step 1: Write failing local-policy, audit pagination, and secret tests**

```java
@Test
void publishedLocalPolicyControlsRealIngestion() throws Exception {
    publishPolicy("project-alpha", true, List.of("password"), List.of("token-[0-9]+"));
    ingestTraceWithContent("password", "token-1234");
    assertThat(storedContent()).contains("[REDACTED]").doesNotContain("token-1234");
}

@Test
void auditIsCursorPagedAndHasNoMutationEndpoint() throws Exception {
    appendAuditRows("project-alpha", 3);
    mvc.perform(get("/api/v1/projects/project-alpha/settings/audit").param("limit", "2"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.nextCursor").isString());
    mvc.perform(delete("/api/v1/projects/project-alpha/settings/audit/{id}", UUID.randomUUID()))
            .andExpect(status().isMethodNotAllowed());
}
```

- [x] **Step 2: Run focused backend/frontend tests and verify RED**

Run: `./mvnw -pl backend -Dtest=SecurityPolicyControlPlaneHttpTest,AuditQueryHttpTest test`

Run: `cd frontend && pnpm exec vitest run src/features/settings/SecurityPolicyPage.test.tsx src/features/settings/AuditLogPage.test.tsx`

Expected: endpoints are absent and local ingestion still uses the hard-coded content-disabled policy.

- [x] **Step 3: Implement policy/retention/audit services and pages**

Change `CapturePolicyService` to accept `ProjectSlugDirectory` and resolve slug before loading the
current UUID-scoped policy. Remove only the local hard-coded redaction-policy override after the
bootstrap guarantees a disabled policy. Add `CapturePolicyRepository.list(UUID, int)` newest first.

`RetentionPolicyManagement` validates each duration against the contract's fixed min/max and writes
an audit digest. `AuditQuery` uses `(occurred_at DESC, internal_id DESC)` cursors, a limit range
1–100, and optional actor/action/target/from/to filters. Audit DTOs expose `summaryDigest` only.

The security page edits fixed keys as normalized chips and regex rules as individual fields, shows
server compile errors, and requires confirmation before enabling capture. The audit page stores
filters in the URL and provides no edit/delete controls.

```java
public interface AuditQuery {
    AuditPage find(UUID projectId, AuditFilter filter, int limit, String cursor);
}
```

- [x] **Step 4: Run policy, retention, audit, ingestion, frontend, and build checks**

Run: `./mvnw -pl backend -Dtest=SecurityPolicyControlPlaneHttpTest,AuditQueryHttpTest,CapturePolicyServiceTest,RetentionCoordinatorTest,AuthenticationIngestionHttpTest test`

Run: `cd frontend && pnpm run generate:security-api && pnpm exec vitest run src/features/settings && pnpm run build`

Expected: PASS; disabled remains default, enabled policy redacts before persistence, and audit is read-only.

- [x] **Step 5: Commit security governance**

```bash
git add specs/014-security-hardening backend/src/main/java/io/springagentops/security backend/src/main/java/io/springagentops/runtime backend/src/test/java/io/springagentops/security frontend
git commit -m "Add security policy and audit console"
```

### Task 12: End-to-end workflow, responsive visual regression, accessibility, and documentation

**Files:**
- Create: `frontend/e2e/console-workflow.spec.ts`
- Create: `frontend/e2e/console-accessibility.spec.ts`
- Modify: `frontend/e2e/trace-console.spec.ts`
- Create: `frontend/e2e/console-workflow.spec.ts-snapshots/project-overview-chromium.png`
- Create: `frontend/e2e/console-workflow.spec.ts-snapshots/project-overview-mobile.png`
- Create: `frontend/e2e/console-workflow.spec.ts-snapshots/evaluation-run-chromium.png`
- Modify: `frontend/scripts/check-bundle-size.mjs`
- Modify: `docs/用户手册.md`
- Modify: `docs/系统设计.md`
- Modify: `docs/测试文档.md`
- Modify: `docs/开发日志.md`
- Modify: `README.md`
- Modify: `tools/docs/test_documentation_delivery.py`

**Interfaces:**
- Consumes: every completed console route and API.
- Produces: one reproducible full workflow and documented local operation.

- [x] **Step 1: Write the failing cross-feature Playwright and documentation checks**

```ts
test("project owner completes the evaluation and governance workflow", async ({ page }) => {
  await page.goto("/projects/project-alpha/overview");
  await createAndPublishDataset(page, "Checkout regressions");
  await createSuiteAndRun(page, "Checkout suite");
  await setBaselineAndCompare(page, "main");
  await createAndEvaluateGate(page, "PR regression gate");
  await bindRepository(page, "springagentops/demo");
  await expect(page.getByText("Repository bound")).toBeVisible();
});
```

Add documentation assertions for every new top-level route and the statement that raw API Keys are
shown once and never stored by the browser.

- [x] **Step 2: Run E2E/documentation checks and verify RED**

Run: `cd frontend && pnpm exec playwright test e2e/console-workflow.spec.ts e2e/console-accessibility.spec.ts`

Run: `python tools/docs/test_documentation_delivery.py`

Expected: workflow helpers/routes and documentation references are missing.

- [x] **Step 3: Complete fixtures, responsive states, docs, and bundle budgets**

Use isolated API-backed fixtures or the repository's existing deterministic local services; do not
replace domain APIs with page-level mocks. Test desktop and mobile navigation, keyboard dialogs,
all page headings, and axe-core with no serious/critical violations. Update bundle checks for lazy
chunks so each feature chunk is bounded and the initial entry does not absorb all pages. Document
the navigation, lifecycle operations, local OWNER behavior, API Key show-once rule, capture default,
and troubleshooting request IDs.

```js
const limits = {
  initialEntryBytes: 180_000,
  lazyFeatureChunkBytes: 140_000,
};
```

- [x] **Step 4: Run the complete verification matrix**

Run: `./mvnw test`

Run: `python tools/contract-validation/validate_contracts.py`

Run: `python tools/docs/test_documentation_delivery.py`

Run: `cd frontend && pnpm test && pnpm run build && pnpm run check:bundle && pnpm exec playwright test`

Expected: all commands exit 0; generated contracts are clean; no serious/critical accessibility
violations; existing and new visual snapshots match.

- [x] **Step 5: Commit final verification and documentation**

```bash
git add frontend/e2e frontend/scripts README.md docs tools/docs
git commit -m "Complete console workflow verification"
```

## Final Acceptance Checklist

- [x] Every route in the approved design renders inside `ProjectShell` in both locales.
- [x] Every displayed resource originates from a real authorized backend API.
- [x] Dataset → Run → Baseline → Comparison → Gate → GitHub primary workflow passes.
- [x] API Key creation/rotation is show-once and managed keys ingest into the public Project slug.
- [x] Local capture remains disabled by default and an enabled published policy is effective.
- [x] Project archive and cross-Project negative tests reject writes.
- [x] Audit is cursor-paged, secret-free, append-only, and has no mutation endpoint.
- [x] Existing Trace behavior and visual snapshots remain valid inside the new shell.
- [x] Backend tests, frontend tests, OpenAPI validation, documentation validation, production build,
      bundle check, accessibility checks, and Playwright suite all pass.
