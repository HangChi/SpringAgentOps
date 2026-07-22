import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import axe from "axe-core";
import { vi } from "vitest";

import { App } from "../../app/App";
import type { TraceApi } from "../../shared/api/trace-api";
import { traceOne, tracePage, traceTwo } from "../../test/fixtures";

function api(overrides: Partial<TraceApi> = {}): TraceApi {
  return {
    listTraces: vi.fn().mockResolvedValue(tracePage()),
    getTraceDetail: vi.fn(),
    getSpanContent: vi.fn(),
    ...overrides,
  };
}

describe("Trace list", () => {
  beforeEach(() => {
    window.history.replaceState({}, "", "/projects/project-alpha/traces");
  });

  it("shows actionable empty guidance and has no serious accessibility violations", async () => {
    const { container } = render(<App api={api({ listTraces: vi.fn().mockResolvedValue(tracePage([])) })} />);

    expect(await screen.findByRole("heading", { name: "No traces in this window" })).toBeVisible();
    expect(screen.getByText(/widen the time window or verify that trace ingestion is connected/i)).toBeVisible();
    const results = await axe.run(container, { rules: { "color-contrast": { enabled: false } } });
    expect(results.violations.filter((violation) => violation.impact === "critical" || violation.impact === "serious"))
      .toEqual([]);
  });

  it("restores filters from the URL and replaces URL state on apply", async () => {
    window.history.replaceState({}, "", "/projects/project-alpha/traces?status=ERROR&serviceName=checkout-service");
    const traceApi = api();
    const user = userEvent.setup();
    render(<App api={traceApi} />);

    expect(await screen.findByRole("combobox", { name: "Status" })).toHaveValue("ERROR");
    expect(screen.getByRole("textbox", { name: "Service" })).toHaveValue("checkout-service");
    await waitFor(() => expect(traceApi.listTraces).toHaveBeenCalledWith(
      "project-alpha",
      expect.objectContaining({ status: "ERROR", serviceName: "checkout-service" }),
      expect.any(AbortSignal),
    ));

    await user.type(screen.getByRole("textbox", { name: "Tool" }), "inventory.lookup");
    await user.click(screen.getByRole("button", { name: "Apply filters" }));
    expect(window.location.search).toContain("tool=inventory.lookup");
    expect(window.location.search).not.toContain("cursor=");
  });

  it("renders dense result columns and appends cursor pages without persisting the cursor", async () => {
    const listTraces = vi.fn().mockImplementation((_project, params) =>
      Promise.resolve(params.cursor ? tracePage([traceTwo]) : tracePage([traceOne], "signed-cursor")));
    const user = userEvent.setup();
    render(<App api={api({ listTraces })} />);

    expect(await screen.findByRole("link", { name: /checkout-service/i })).toBeVisible();
    expect(screen.getByRole("columnheader", { name: "Latency" })).toBeVisible();
    expect(screen.getByText("1,248")).toBeVisible();
    expect(screen.getByText("$0.0421")).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Load next 50 traces" }));
    expect(await screen.findByRole("link", { name: /billing-service/i })).toBeVisible();
    expect(listTraces).toHaveBeenLastCalledWith(
      "project-alpha",
      expect.objectContaining({ cursor: "signed-cursor" }),
      expect.any(AbortSignal),
    );
    expect(window.location.search).not.toContain("cursor=");
    expect(localStorage).toHaveLength(0);
  });

  it("maps authorization, rate limit, and retryable errors to concrete recovery actions", async () => {
    const user = userEvent.setup();
    const listTraces = vi.fn()
      .mockRejectedValueOnce({ status: 401 })
      .mockRejectedValueOnce({ status: 429 })
      .mockResolvedValueOnce(tracePage([traceOne]));
    render(<App api={api({ listTraces })} />);

    expect(await screen.findByRole("heading", { name: "Project access could not be verified" })).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Retry trace query" }));
    expect(await screen.findByRole("heading", { name: "Query rate limit reached" })).toBeVisible();
    expect(screen.getByText(/wait a moment, then retry/i)).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Retry trace query" }));
    expect(await screen.findByRole("link", { name: /checkout-service/i })).toBeVisible();
  });
});
