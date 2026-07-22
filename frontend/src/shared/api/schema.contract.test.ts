import { readFileSync } from "node:fs";
import { resolve } from "node:path";

describe("005 generated API declaration", () => {
  it("contains the three Trace Query operations", () => {
    const declaration = readFileSync(resolve("src/shared/api/schema.d.ts"), "utf8");

    expect(declaration).toContain("listTraces");
    expect(declaration).toContain("getTraceDetail");
    expect(declaration).toContain("getSpanContent");
    expect(declaration).not.toContain("opaqueReference");
  });
});
