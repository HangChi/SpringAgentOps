import { expect, test, type Page } from "@playwright/test";

const projectId = "11111111-1111-1111-1111-111111111111";

async function installConsoleApi(page: Page) {
  await page.route("**/api/v1/projects/project-alpha/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    let body: unknown = { items: [], nextCursor: null };
    if (path.endsWith("/overview")) body = { window: "PT24H", traceMetrics: { traceCount: 0, successfulCount: 0, errorCount: 0, successRate: null, p95DurationMs: null, tokenCount: 0, estimatedCost: "0.00000000" }, recentRuns: [], baselines: [], activeGates: [], github: { connected: false, activeRepositoryCount: 0, repositories: [] } };
    else if (path.endsWith("/quality-gates")) body = { items: [] };
    else if (path.endsWith("/github/status")) body = { appConfigured: false, webhookConfigured: false, installations: [], repositories: [], recentChecks: [] };
    else if (path.endsWith("/settings")) body = { slug: "project-alpha", project: { id: projectId, organizationId: "local", name: "Project Alpha", state: "ACTIVE", createdAt: new Date().toISOString(), updatedAt: new Date().toISOString(), version: 1 }, environments: [], canManage: true };
    else if (path.endsWith("/settings/api-keys")) body = { items: [] };
    else if (path.endsWith("/settings/security")) body = { current: null, history: [], retention: { projectId, traceDays: 30, contentDays: 7, githubDeliveryDays: 30, updatedAt: new Date().toISOString(), updatedBy: "system", version: 0 }, retentionRuns: [] };
    else if (path.endsWith("/settings/audit")) body = { items: [], nextCursor: null };
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
  });
}

test.beforeEach(async ({ page }) => installConsoleApi(page));

test("every project console area is reachable from the shared shell", async ({ page }) => {
  const routes: Array<[string, string]> = [
    ["overview", "Project overview"], ["datasets", "Datasets"],
    ["evaluation/suites", "Evaluation suites"], ["evaluation/runs", "Evaluation runs"],
    ["evaluation/comparisons", "Baseline comparisons"], ["evaluation/quality-gates", "Quality gates"],
    ["integrations/github", "GitHub integration"], ["settings/project", "Project settings"],
    ["settings/api-keys", "API keys"], ["settings/security", "Security policy"],
    ["settings/audit", "Audit log"],
  ];
  for (const [path, heading] of routes) {
    await page.goto(`/projects/project-alpha/${path}`);
    await expect(page.getByRole("heading", { name: heading, exact: true })).toBeVisible();
  }
});

test("mobile project navigation exposes governance routes", async ({ page }, testInfo) => {
  test.skip(testInfo.project.name !== "mobile");
  await page.goto("/projects/project-alpha/overview");
  await page.getByRole("button", { name: "Open project navigation" }).click();
  await expect(page.getByRole("link", { name: "API keys" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Audit log" })).toBeVisible();
});
