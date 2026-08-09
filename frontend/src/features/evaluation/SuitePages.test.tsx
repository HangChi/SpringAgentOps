import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { HttpResponse, http } from "msw";
import { setupServer } from "msw/node";

import { App } from "../../app/App";
import type { TraceApi } from "../../shared/api/trace-api";

const server = setupServer();
const datasetId = "11111111-1111-1111-1111-111111111111";
const versionId = "22222222-2222-2222-2222-222222222222";
const suiteId = "33333333-3333-3333-3333-333333333333";
const now = "2026-08-09T08:00:00Z";

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

const traceApi: TraceApi = {
  listTraces: async () => ({ items: [], nextCursor: null, queryWindow: { from: "", to: "" } }),
  getTraceDetail: async () => { throw new Error("not used"); },
  getSpanContent: async () => { throw new Error("not used"); },
};

it("creates a suite from a published dataset version and evaluator definitions", async () => {
  localStorage.setItem("springagentops.locale", "en");
  window.history.replaceState({}, "", "/projects/project-alpha/evaluation/suites");
  server.use(
    http.get("*/evaluation-suites", () => HttpResponse.json({ items: [], nextCursor: null })),
    http.get("*/datasets", () => HttpResponse.json({ items: [{ id: datasetId, projectId: "project-alpha", name: "Checkout", description: null, status: "ACTIVE", latestVersion: 1, createdAt: now, updatedAt: now }], nextCursor: null })),
    http.get(`*/datasets/${datasetId}/versions`, () => HttpResponse.json({ items: [{ id: versionId, datasetId, number: 1, state: "PUBLISHED", caseCount: 4, createdAt: now, publishedAt: now }] })),
    http.post("*/evaluation-suites", () => HttpResponse.json({ id: suiteId, projectId: "project-alpha", name: "Checkout suite", revision: 1, datasetVersionId: versionId, endpoint: "http://agent:8090/evaluate", hasSecret: false, evaluatorRefs: [], evaluators: [], limits: { concurrency: 1, timeoutSeconds: 30, maxAttempts: 1, maxResponseBytes: 1048576, maxRunTokens: 0, maxRunCostMicros: 0, failureBudget: 0 }, createdAt: now, updatedAt: now }, { status: 201 })),
  );
  const user = userEvent.setup();
  render(<App api={traceApi} />);

  await user.click(await screen.findByRole("button", { name: "Create suite" }));
  await user.type(screen.getByLabelText("Name"), "Checkout suite");
  await user.selectOptions(screen.getByLabelText("Dataset version"), versionId);
  await user.type(screen.getByLabelText("Agent endpoint"), "http://agent:8090/evaluate");
  await user.click(screen.getByRole("button", { name: "Create" }));
  expect(await screen.findByText("Suite created")).toBeVisible();
});
