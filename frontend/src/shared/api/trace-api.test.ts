import { HttpResponse, http } from "msw";
import { setupServer } from "msw/node";

import { tracePage } from "../../test/fixtures";
import { createTraceApi, TraceApiError } from "./trace-api";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

describe("trace API client", () => {
  it("encodes the project path and sends typed list filters", async () => {
    server.use(http.get("http://api.test/api/v1/projects/:projectId/traces", ({ params, request }) => {
      const url = new URL(request.url);
      expect(params.projectId).toBe("project alpha");
      expect(url.searchParams.get("status")).toBe("ERROR");
      expect(url.searchParams.get("minDurationMs")).toBe("1200");
      expect(url.searchParams.get("limit")).toBe("50");
      expect(url.searchParams.has("cursor")).toBe(false);
      return HttpResponse.json(tracePage());
    }));

    const result = await createTraceApi("http://api.test").listTraces(
      "project alpha",
      { status: "ERROR", minDurationMs: 1_200, limit: 50 },
      new AbortController().signal,
    );

    expect(result.items[0].traceId).toHaveLength(32);
  });

  it("preserves status and problem code for retry/error decisions", async () => {
    server.use(http.get("http://api.test/api/v1/projects/:projectId/traces/:traceId", () =>
      HttpResponse.json(
        { type: "about:blank", title: "Unavailable", status: 503, code: "TRACE_QUERY_UNAVAILABLE", message: "retry", requestId: "req-1", fields: [] },
        { status: 503 },
      ),
    ));

    await expect(createTraceApi("http://api.test").getTraceDetail(
      "project-alpha",
      "4bf92f3577b34da6a3ce929d0e0e4736",
      new AbortController().signal,
    )).rejects.toEqual(expect.objectContaining<Partial<TraceApiError>>({ status: 503, code: "TRACE_QUERY_UNAVAILABLE" }));
  });
});
