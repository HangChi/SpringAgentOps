import { useQuery } from "@tanstack/react-query";
import { useState } from "react";

import type { ContentSlot, TraceApi } from "../../shared/api/trace-api";

const LABELS: Record<ContentSlot, string> = { input: "Input", output: "Output", stackTrace: "Stack trace" };

export function ContentSlotPanel({ api, projectId, traceId, spanId, slot, availability }: { api: TraceApi; projectId: string; traceId: string; spanId: string; slot: ContentSlot; availability: string }) {
  const [expanded, setExpanded] = useState(false);
  const [copyWarning, setCopyWarning] = useState(false);
  const query = useQuery({
    queryKey: ["content", projectId, traceId, spanId, slot],
    queryFn: ({ signal }) => api.getSpanContent(projectId, traceId, spanId, slot, signal),
    enabled: expanded && availability === "AVAILABLE",
    gcTime: 0,
    staleTime: 0,
  });
  const state = query.data?.state ?? availability;
  const value = query.data?.value;

  return <div className="content-slot">
    <div className="content-slot-head"><strong>{LABELS[slot]}</strong><span>{humanState(state)}</span></div>
    {availability === "AVAILABLE" && !expanded ? <button onClick={() => setExpanded(true)}>Load {LABELS[slot].toLowerCase()}</button> : null}
    {expanded && availability === "AVAILABLE" && query.isPending ? <p role="status">Loading {LABELS[slot].toLowerCase()}…</p> : null}
    {expanded && query.isError ? <div role="alert"><p>Content could not be loaded.</p><button onClick={() => query.refetch()}>Retry content</button></div> : null}
    {expanded && query.isSuccess && state === "AVAILABLE" ? <div className="content-value"><pre>{textValue(value)}</pre><button onClick={() => setCopyWarning(true)}>Copy sensitive content</button></div> : null}
    {copyWarning ? <div className="copy-warning" role="alert"><p>Content may contain sensitive data. Copy only to an approved location.</p><button onClick={async () => { await navigator.clipboard.writeText(textValue(value)); setCopyWarning(false); }}>Copy anyway</button><button onClick={() => setCopyWarning(false)}>Cancel</button></div> : null}
  </div>;
}

function humanState(state: string) {
  switch (state) {
    case "NOT_CAPTURED": return "Not captured";
    case "CAPTURED_EMPTY": return "Captured, content is empty";
    case "EXPIRED": return "Expired by retention policy";
    case "DELETED": return "Deleted by retention policy";
    case "AVAILABLE": return "Available on request";
    default: return state;
  }
}

function textValue(value: unknown) {
  return typeof value === "string" ? value : JSON.stringify(value, null, 2);
}
