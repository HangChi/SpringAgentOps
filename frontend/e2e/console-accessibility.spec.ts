import { expect, test } from "@playwright/test";
import axe from "axe-core";

test("project shell has no serious or critical accessibility violations", async ({ page }) => {
  await page.route("**/api/v1/projects/project-alpha/overview**", route => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ window: "PT24H", traceMetrics: { traceCount: 0, successfulCount: 0, errorCount: 0, successRate: null, p95DurationMs: null, tokenCount: 0, estimatedCost: "0.00000000" }, recentRuns: [], baselines: [], activeGates: [], github: { connected: false, activeRepositoryCount: 0, repositories: [] } }) }));
  await page.goto("/projects/project-alpha/overview");
  await expect(page.getByRole("heading", { name: "Project overview" })).toBeVisible();
  await page.addScriptTag({ content: axe.source });
  const violations = await page.evaluate(async () => (await (window as typeof window & { axe: typeof axe }).axe.run(document, { resultTypes: ["violations"] })).violations.filter(item => ["serious", "critical"].includes(item.impact ?? "")));
  expect(violations).toEqual([]);
});
