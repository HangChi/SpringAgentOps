import { describe, expect, it } from "vitest";
import { makeRule } from "./quality-gate-model";

describe("quality gate rule editor", () => {
  it("creates every supported rule kind with safe defaults", () => {
    expect(makeRule("SUCCESS_RATE_MAX_DROP_PERCENT", 0).threshold).toBe(0);
    expect(makeRule("CORE_CASES_MUST_PASS", 1).caseIds).toEqual(["case-id"]);
    expect(makeRule("SECURITY_EVALUATOR_ZERO_FAILURES", 2).evaluatorSelector).toEqual({ tag: "security" });
  });
});
