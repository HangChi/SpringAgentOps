import { describe, expect, it } from "vitest";
import { classifyComparison, signedDelta } from "./comparison-view";

describe("comparison presentation", () => {
  it("emphasizes regressions as signed deltas", () => {
    expect(classifyComparison({ newFailures: ["checkout-timeout"], fixed: [] })).toBe("Regressed");
    expect(signedDelta(0.182, "latency")).toBe("+18.2% latency");
  });
});
