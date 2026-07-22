import type { SpanDetail } from "../../shared/api/trace-api";

export interface SpanRow {
  span: SpanDetail;
  depth: number;
  visualDepth: number;
  diagnostic: "ORPHAN" | null;
  ancestors: string[];
}

export function buildSpanRows(spans: SpanDetail[]): SpanRow[] {
  const byId = new Map(spans.map((span) => [span.spanId, span]));
  return spans.map((span) => {
    const visited = new Set([span.spanId]);
    const ancestors: string[] = [];
    let parentId = span.parentSpanId ?? null;
    let diagnostic: "ORPHAN" | null = span.relation === "ORPHAN" ? "ORPHAN" : null;
    while (parentId) {
      if (visited.has(parentId)) {
        diagnostic = "ORPHAN";
        break;
      }
      visited.add(parentId);
      const parent = byId.get(parentId);
      if (!parent) {
        diagnostic = "ORPHAN";
        break;
      }
      ancestors.unshift(parentId);
      parentId = parent.parentSpanId ?? null;
    }
    return { span, depth: ancestors.length, visualDepth: Math.min(ancestors.length, 12), diagnostic, ancestors };
  });
}

export function timelinePosition(startedAt: string, endedAt: string | null | undefined, traceStart: string, traceEnd: string) {
  const origin = Date.parse(traceStart);
  const duration = Math.max(1, Date.parse(traceEnd) - origin);
  const left = clamp(((Date.parse(startedAt) - origin) / duration) * 100);
  const end = endedAt ? Date.parse(endedAt) : Date.parse(startedAt);
  const width = Math.max(0.75, clamp(((end - Date.parse(startedAt)) / duration) * 100));
  return { left, width: Math.min(width, 100 - left) };
}

function clamp(value: number) {
  return Math.max(0, Math.min(100, value));
}
