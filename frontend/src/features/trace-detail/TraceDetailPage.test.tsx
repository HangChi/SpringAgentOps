import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { vi } from "vitest";

import { App } from "../../app/App";
import type { TraceApi } from "../../shared/api/trace-api";
import { traceDetail, tracePage } from "../../test/fixtures";

function api(overrides: Partial<TraceApi> = {}): TraceApi {
  return {
    listTraces: vi.fn().mockResolvedValue(tracePage()),
    getTraceDetail: vi.fn().mockResolvedValue(traceDetail),
    getSpanContent: vi.fn().mockResolvedValue({ state: "AVAILABLE", mediaType: "text/plain", value: "safe output" }),
    ...overrides,
  };
}

describe("Trace detail", () => {
  beforeEach(() => {
    window.history.replaceState({}, "", `/projects/project-alpha/traces/${traceDetail.trace.traceId}`);
  });

  it("synchronizes tree, waterfall, hash selection, keyboard navigation, and inspector", async () => {
    const user = userEvent.setup();
    render(<App api={api()} />);

    const root = await screen.findByRole("treeitem", { name: /Checkout agent/ });
    expect(screen.getByRole("img", { name: "Shared trace timeline" })).toBeVisible();
    await user.click(screen.getByRole("button", { name: /Select waterfall span Generate answer/ }));
    expect(screen.getByRole("treeitem", { name: /Generate answer/ })).toHaveAttribute("aria-selected", "true");
    expect(window.location.hash).toBe("#span=b7ad6b7169203331");
    expect(screen.getByRole("heading", { name: "Generate answer" })).toBeVisible();
    expect(screen.getAllByText("gpt-5")).not.toHaveLength(0);

    root.focus();
    await user.keyboard("{ArrowDown}");
    expect(screen.getByRole("treeitem", { name: /Generate answer/ })).toHaveFocus();
    expect(screen.getByText(/Orphan span/)).toBeVisible();
  });

  it("never prefetches content and exposes all content lifecycle states", async () => {
    const getSpanContent = vi.fn()
      .mockRejectedValueOnce({ status: 503 })
      .mockResolvedValueOnce({ state: "CAPTURED_EMPTY", mediaType: "application/json", value: {} });
    const user = userEvent.setup();
    render(<App api={api({ getSpanContent })} />);

    await screen.findByRole("heading", { name: "Checkout agent" });
    expect(getSpanContent).not.toHaveBeenCalled();
    expect(screen.getAllByText("Not captured")).not.toHaveLength(0);
    await user.click(screen.getByRole("button", { name: "Load output" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Content could not be loaded");
    await user.click(screen.getByRole("button", { name: "Retry content" }));
    await waitFor(() => expect(getSpanContent).toHaveBeenCalledTimes(2));
    expect(await screen.findByText("Captured, content is empty")).toBeVisible();
    await user.click(screen.getByRole("treeitem", { name: /inventory.lookup/ }));
    expect(screen.getByText("Expired by retention policy")).toBeVisible();
    expect(screen.getByText("Deleted by retention policy")).toBeVisible();
    expect(screen.getByRole("heading", { name: "Error" })).toBeVisible();
    expect(screen.getByText("Span reported an error.")).toBeVisible();
    expect(localStorage).toHaveLength(0);
    expect(sessionStorage).toHaveLength(0);
  });

  it("requires a second explicit action before copying sensitive content", async () => {
    const user = userEvent.setup();
    const writeText = vi.spyOn(navigator.clipboard, "writeText").mockResolvedValue(undefined);
    render(<App api={api()} />);

    await screen.findByRole("heading", { name: "Checkout agent" });
    await user.click(screen.getByRole("button", { name: "Load output" }));
    expect(await screen.findByText("safe output")).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Copy sensitive content" }));
    expect(writeText).not.toHaveBeenCalled();
    expect(screen.getByRole("alert")).toHaveTextContent(/may contain sensitive data/i);
    await user.click(screen.getByRole("button", { name: "Copy anyway" }));
    await waitFor(() => expect(writeText).toHaveBeenCalledWith("safe output"));
  });
});
