import { render, screen } from "@testing-library/react";
import axe from "axe-core";
import { HttpResponse, http } from "msw";
import { setupServer } from "msw/node";

import { App } from "../../app/App";
import type { TraceApi } from "../../shared/api/trace-api";

const server = setupServer();

const overviewFixture = {
  window: "PT24H",
  traceMetrics: {
    traceCount: 125,
    successfulCount: 123,
    errorCount: 2,
    successRate: 98.4,
    p95DurationMs: 860,
    tokenCount: 12480,
    estimatedCost: "4.24000000",
  },
  recentRuns: [{
    id: "11111111-1111-1111-1111-111111111111",
    suiteId: "22222222-2222-2222-2222-222222222222",
    suiteName: "Checkout regression",
    status: "FAILED",
    passedCount: 18,
    failedCount: 2,
    errorCount: 0,
    totalCount: 20,
    createdAt: "2026-08-09T07:00:00Z",
    completedAt: "2026-08-09T07:04:00Z",
  }],
  baselines: [{
    suiteId: "22222222-2222-2222-2222-222222222222",
    suiteName: "Checkout regression",
    channel: "main",
    runId: "33333333-3333-3333-3333-333333333333",
    updatedAt: "2026-08-08T12:00:00Z",
  }],
  activeGates: [{
    id: "44444444-4444-4444-4444-444444444444",
    name: "Production readiness",
    version: 3,
    updatedAt: "2026-08-08T13:00:00Z",
  }],
  github: { connected: true, activeRepositoryCount: 1, repositories: ["acme/checkout"] },
};

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

const traceApi: TraceApi = {
  listTraces: async () => ({ items: [], nextCursor: null, queryWindow: { from: "", to: "" } }),
  getTraceDetail: async () => { throw new Error("not used"); },
  getSpanContent: async () => { throw new Error("not used"); },
};

describe("Project overview", () => {
  beforeEach(() => {
    localStorage.setItem("springagentops.locale", "en");
    window.history.replaceState({}, "", "/projects/project-alpha/overview");
  });

  it("shows 24-hour signals and links failed traces", async () => {
    server.use(http.get("*/api/v1/projects/project-alpha/overview", () => HttpResponse.json(overviewFixture)));
    const { container } = render(<App api={traceApi} />);

    expect(await screen.findByText("98.4%")).toBeVisible();
    expect(screen.getByText("125")).toBeVisible();
    expect(screen.getByRole("link", { name: "Inspect failed traces" })).toHaveAttribute(
      "href", expect.stringContaining("status=ERROR"),
    );
    expect(screen.getByRole("link", { name: "Checkout regression run" })).toBeVisible();
    expect(screen.getByText("acme/checkout")).toBeVisible();

    const results = await axe.run(container, { rules: { "color-contrast": { enabled: false } } });
    expect(results.violations.filter((violation) => violation.impact === "critical" || violation.impact === "serious"))
      .toEqual([]);
  });
});
