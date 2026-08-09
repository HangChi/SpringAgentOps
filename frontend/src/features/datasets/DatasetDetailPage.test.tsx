import { render, screen } from "@testing-library/react";
import { HttpResponse, http } from "msw";
import { setupServer } from "msw/node";

import { App } from "../../app/App";
import type { TraceApi } from "../../shared/api/trace-api";

const server = setupServer();
const datasetId = "22222222-2222-2222-2222-222222222222";
const now = "2026-08-09T08:00:00Z";
const publishedDataset = { id: datasetId, projectId: "project-alpha", name: "Published regressions", description: "Release coverage", status: "ACTIVE", latestVersion: 1, createdAt: now, updatedAt: now };
const publishedVersion = { id: "33333333-3333-3333-3333-333333333333", datasetId, number: 1, state: "PUBLISHED", caseCount: 1, createdAt: now, publishedAt: now };

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

const traceApi: TraceApi = {
  listTraces: async () => ({ items: [], nextCursor: null, queryWindow: { from: "", to: "" } }),
  getTraceDetail: async () => { throw new Error("not used"); },
  getSpanContent: async () => { throw new Error("not used"); },
};

describe("Dataset detail", () => {
  beforeEach(() => {
    localStorage.setItem("springagentops.locale", "en");
    window.history.replaceState({}, "", `/projects/project-alpha/datasets/${datasetId}`);
  });

  it("keeps published versions read-only and exports JSONL", async () => {
    server.use(
      http.get(`*/api/v1/projects/project-alpha/datasets/${datasetId}`, () => HttpResponse.json(publishedDataset)),
      http.get(`*/api/v1/projects/project-alpha/datasets/${datasetId}/versions`, () => HttpResponse.json({ items: [publishedVersion] })),
      http.get(`*/api/v1/projects/project-alpha/datasets/${datasetId}/versions/1/export`, () => new HttpResponse('{"id":"case-1","name":"Case 1","input":{}}\n', { headers: { "Content-Type": "application/x-ndjson;version=1" } })),
    );
    render(<App api={traceApi} />);

    expect(await screen.findByText("Published")).toBeVisible();
    expect(screen.queryByRole("button", { name: "Save cases" })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Export JSONL" })).toHaveAttribute("download");
  });
});
