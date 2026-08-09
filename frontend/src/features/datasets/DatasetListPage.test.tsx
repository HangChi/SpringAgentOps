import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { HttpResponse, http } from "msw";
import { setupServer } from "msw/node";

import { App } from "../../app/App";
import type { TraceApi } from "../../shared/api/trace-api";

const server = setupServer();
const datasetId = "11111111-1111-1111-1111-111111111111";
const now = "2026-08-09T08:00:00Z";
const created = { id: datasetId, projectId: "project-alpha", name: "Checkout regressions", description: null, status: "ACTIVE", latestVersion: 0, createdAt: now, updatedAt: now };

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

const traceApi: TraceApi = {
  listTraces: async () => ({ items: [], nextCursor: null, queryWindow: { from: "", to: "" } }),
  getTraceDetail: async () => { throw new Error("not used"); },
  getSpanContent: async () => { throw new Error("not used"); },
};

describe("Dataset list", () => {
  beforeEach(() => {
    localStorage.setItem("springagentops.locale", "en");
    window.history.replaceState({}, "", "/projects/project-alpha/datasets");
  });

  it("creates a dataset then navigates to its real detail route", async () => {
    server.use(
      http.get("*/api/v1/projects/project-alpha/datasets", () => HttpResponse.json({ items: [], nextCursor: null })),
      http.post("*/api/v1/projects/project-alpha/datasets", () => HttpResponse.json(created, { status: 201 })),
      http.get(`*/api/v1/projects/project-alpha/datasets/${datasetId}`, () => HttpResponse.json(created)),
      http.get(`*/api/v1/projects/project-alpha/datasets/${datasetId}/versions`, () => HttpResponse.json({ items: [] })),
    );
    const user = userEvent.setup();
    render(<App api={traceApi} />);

    await user.click(await screen.findByRole("button", { name: "Create dataset" }));
    await user.type(screen.getByLabelText("Name"), "Checkout regressions");
    await user.click(screen.getByRole("button", { name: "Create" }));
    expect(await screen.findByRole("heading", { name: "Checkout regressions" })).toBeVisible();
    expect(window.location.pathname).toMatch(/\/datasets\/[0-9a-f-]{36}$/);
  });
});
