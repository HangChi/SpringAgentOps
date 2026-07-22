import { buildSpanRows, timelinePosition } from "./span-model";

describe("flat span model", () => {
  it("handles 1000 deep spans and cycles without recursion", () => {
    const spans = Array.from({ length: 1_000 }, (_, index) => ({
      spanId: index.toString(16).padStart(16, "0"),
      parentSpanId: index === 0 ? null : (index - 1).toString(16).padStart(16, "0"),
      relation: index === 999 ? "ORPHAN" : index === 0 ? "ROOT" : "CHILD",
      type: "AGENT",
      kind: "INTERNAL",
      name: `Span ${index}`,
      startedAt: new Date(Date.UTC(2026, 6, 20, 10, 0, 0, index)).toISOString(),
      endedAt: new Date(Date.UTC(2026, 6, 20, 10, 0, 1, index)).toISOString(),
      status: { code: "OK" },
      attributes: {},
      events: [],
      links: [],
      contentAvailability: { input: "NOT_CAPTURED", output: "NOT_CAPTURED", stackTrace: "NOT_CAPTURED" },
    }));
    spans[500].parentSpanId = spans[501].spanId;
    spans[501].parentSpanId = spans[500].spanId;

    const rows = buildSpanRows(spans);

    expect(rows).toHaveLength(1_000);
    expect(rows[500].diagnostic).toBe("ORPHAN");
    expect(rows[501].diagnostic).toBe("ORPHAN");
    expect(Math.max(...rows.map((row) => row.visualDepth))).toBeLessThanOrEqual(12);
  });

  it("maps every span onto one shared timeline", () => {
    expect(timelinePosition(
      "2026-07-20T10:00:01Z",
      "2026-07-20T10:00:03Z",
      "2026-07-20T10:00:00Z",
      "2026-07-20T10:00:04Z",
    )).toEqual({ left: 25, width: 50 });
  });
});
