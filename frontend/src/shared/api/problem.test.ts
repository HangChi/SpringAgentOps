import { describe, expect, it } from "vitest";

import { readApiProblem } from "./problem";

describe("readApiProblem", () => {
  it("normalizes request id and field violations", async () => {
    const response = Response.json(
      {
        code: "INVALID_REQUEST",
        message: "The request is invalid",
        requestId: "req-7",
        fields: [{ path: "/name", message: "Name is required" }],
      },
      { status: 400 },
    );

    await expect(readApiProblem(response)).resolves.toEqual({
      status: 400,
      code: "INVALID_REQUEST",
      message: "The request is invalid",
      requestId: "req-7",
      fields: [{ path: "/name", message: "Name is required" }],
    });
  });

  it("returns a stable fallback when the response is not JSON", async () => {
    const response = new Response("gateway unavailable", { status: 503 });

    await expect(readApiProblem(response)).resolves.toEqual({
      status: 503,
      code: "HTTP_503",
      message: "The request could not be completed.",
      fields: [],
    });
  });
});
