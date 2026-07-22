import { useQuery } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { useVirtualizer } from "@tanstack/react-virtual";

import type { SpanDetail, TraceApi, TraceDetail } from "../../shared/api/trace-api";
import { QueryError } from "../../shared/ui/QueryError";
import { ContentSlotPanel } from "./ContentSlotPanel";
import { buildSpanRows, timelinePosition } from "./span-model";

export function TraceDetailPage({ api }: { api: TraceApi }) {
  const { projectId = "", traceId = "" } = useParams();
  const query = useQuery({ queryKey: ["trace", projectId, traceId], queryFn: ({ signal }) => api.getTraceDetail(projectId, traceId, signal) });

  if (query.isPending) return <main id="main-content" className="page-shell"><section className="loading-panel" aria-label="Loading trace detail" aria-busy="true"><div /><div /><div /></section></main>;
  if (query.isError) return <main id="main-content" className="page-shell"><QueryError error={query.error} onRetry={() => query.refetch()} /></main>;
  return <TraceDetailView api={api} projectId={projectId} detail={query.data} />;
}

function TraceDetailView({ api, projectId, detail }: { api: TraceApi; projectId: string; detail: TraceDetail }) {
  const rows = buildSpanRows(detail.spans);
  const hashId = new URLSearchParams(window.location.hash.replace(/^#/, "")).get("span");
  const [selectedId, setSelectedId] = useState(() => rows.some((row) => row.span.spanId === hashId) ? hashId! : rows[0]?.span.spanId ?? "");
  const [inspectorOpen, setInspectorOpen] = useState(false);
  const selected = rows.find((row) => row.span.spanId === selectedId) ?? rows[0];
  const ancestors = new Set(selected?.ancestors ?? []);
  const rootStart = detail.trace.startedAt;
  const rootEnd = new Date(Date.parse(rootStart) + Math.max(1, detail.trace.durationMs)).toISOString();
  const buttons = useRef(new Map<string, HTMLButtonElement>());
  const scroller = useRef<HTMLDivElement>(null);
  const virtual = useVirtualizer({ count: rows.length, getScrollElement: () => scroller.current, estimateSize: () => 46, overscan: 8, enabled: rows.length > 100 });
  const visible = rows.length > 100 ? virtual.getVirtualItems().map((item) => ({ row: rows[item.index], index: item.index, start: item.start })) : rows.map((row, index) => ({ row, index, start: index * 46 }));

  function select(spanId: string) {
    setSelectedId(spanId);
    setInspectorOpen(true);
    window.history.replaceState({}, "", `${window.location.pathname}${window.location.search}#span=${spanId}`);
  }

  function onTreeKey(index: number, key: string) {
    const next = key === "ArrowDown" ? Math.min(rows.length - 1, index + 1) : key === "ArrowUp" ? Math.max(0, index - 1) : index;
    if (next !== index) {
      select(rows[next].span.spanId);
      if (rows.length > 100) virtual.scrollToIndex(next, { align: "auto" });
      queueMicrotask(() => buttons.current.get(rows[next].span.spanId)?.focus());
    }
  }

  return <main id="main-content" className="detail-shell">
    <section className="detail-header">
      <div><Link className="back-link" to={`/projects/${encodeURIComponent(projectId)}/traces`}>← All traces</Link><p className="breadcrumb mono">{detail.trace.traceId}</p><h1>{detail.trace.serviceName ?? "Trace detail"}</h1></div>
      <dl className="trace-summary"><div><dt>Status</dt><dd>{detail.trace.status ?? "UNSET"}</dd></div><div><dt>Duration</dt><dd className="mono">{detail.trace.durationMs} ms</dd></div><div><dt>Spans</dt><dd className="mono">{rows.length}</dd></div><div><dt>Completion</dt><dd>{detail.completion}</dd></div></dl>
    </section>
    <section className="execution-layout" aria-label="Trace execution">
      <div className="execution-field">
        <div className="execution-head"><span>Execution tree</span><div role="img" aria-label="Shared trace timeline" className="time-ruler"><i>0</i><i>25%</i><i>50%</i><i>75%</i><i>100%</i></div></div>
        <div ref={scroller} className="span-scroll" role="tree" aria-label="Span execution tree">
          <div className="span-canvas" style={{ height: rows.length > 100 ? virtual.getTotalSize() : rows.length * 46 }}>
            {visible.map(({ row, index, start }) => {
              const span = row.span;
              const position = timelinePosition(span.startedAt, span.endedAt, rootStart, rootEnd);
              const selectedRow = span.spanId === selectedId;
              const ancestor = ancestors.has(span.spanId);
              return <div key={span.spanId} className={`span-row ${selectedRow ? "is-selected" : ""} ${ancestor ? "is-ancestor" : ""}`} style={{ transform: `translateY(${start}px)` }}>
                <button ref={(node) => { if (node) buttons.current.set(span.spanId, node); }} role="treeitem" aria-level={row.depth + 1} aria-selected={selectedRow} tabIndex={selectedRow ? 0 : -1} className="tree-node" style={{ paddingInlineStart: `${14 + row.visualDepth * 18}px` }} onClick={() => select(span.spanId)} onKeyDown={(event) => onTreeKey(index, event.key)}>
                  <span className={`span-kind kind-${span.type.toLowerCase()}`} aria-hidden="true">{span.type.slice(0, 1)}</span><span><strong>{span.name ?? span.type}</strong><small>{span.type}{row.diagnostic ? " · Orphan span" : ""}</small></span>
                </button>
                <button className="waterfall-track" aria-label={`Select waterfall span ${span.name ?? span.type}`} onClick={() => select(span.spanId)} tabIndex={-1}>
                  <span className="time-spine" aria-hidden="true" />
                  <span className={`waterfall-bar status-bar-${statusCode(span).toLowerCase()}`} style={{ left: `${position.left}%`, width: `${position.width}%` }}><i>{duration(span)}</i></span>
                </button>
              </div>;
            })}
          </div>
        </div>
      </div>
      {selected ? <SpanInspector api={api} projectId={projectId} traceId={detail.trace.traceId} span={selected.span} diagnostic={selected.diagnostic} open={inspectorOpen} onClose={() => {
        setInspectorOpen(false);
        queueMicrotask(() => buttons.current.get(selected.span.spanId)?.focus());
      }} /> : null}
    </section>
  </main>;
}

function SpanInspector({ api, projectId, traceId, span, diagnostic, open, onClose }: { api: TraceApi; projectId: string; traceId: string; span: SpanDetail; diagnostic: string | null; open: boolean; onClose: () => void }) {
  const attributes = Object.entries(span.attributes ?? {});
  const model = span.attributes?.["gen_ai.request.model"];
  const tool = span.attributes?.["gen_ai.tool.name"];
  const errorMessage = statusCode(span) === "ERROR"
    ? (typeof span.status?.message === "string" ? span.status.message : "Span reported an error.")
    : null;
  return <aside className={`inspector ${open ? "is-open" : ""}`} aria-label="Span inspector">
    <button className="inspector-close" type="button" aria-label="Close span inspector" onClick={onClose}>Close</button>
    <div className="inspector-title"><span className={`span-kind kind-${span.type.toLowerCase()}`} aria-hidden="true">{span.type.slice(0, 1)}</span><div><p className="eyebrow">{span.type} span</p><h2>{span.name ?? span.type}</h2></div></div>
    {diagnostic ? <p className="diagnostic"><strong>Orphan span</strong> Parent link is missing or cyclic; timing remains available.</p> : null}
    <dl className="inspector-facts"><div><dt>Status</dt><dd>{statusCode(span)}</dd></div><div><dt>Started</dt><dd className="mono">{span.startedAt}</dd></div><div><dt>Duration</dt><dd className="mono">{duration(span)}</dd></div>{model != null ? <div><dt>Model</dt><dd className="mono">{String(model)}</dd></div> : null}{tool != null ? <div><dt>Tool</dt><dd className="mono">{String(tool)}</dd></div> : null}</dl>
    {errorMessage ? <section className="error-block"><h3>Error</h3><p>{errorMessage}</p></section> : null}
    <section className="attribute-block"><h3>Attributes <span>{attributes.length}</span></h3>{attributes.length ? <dl>{attributes.map(([key, value]) => <div key={key}><dt className="mono">{key}</dt><dd className="mono">{formatUnknown(value)}</dd></div>)}</dl> : <p>No attributes recorded.</p>}</section>
    <section className="content-block"><h3>Captured content</h3><p className="privacy-note">Loaded only when requested. Content is never stored by this console.</p>
      <ContentSlotPanel key={`${span.spanId}-input`} api={api} projectId={projectId} traceId={traceId} spanId={span.spanId} slot="input" availability={span.contentAvailability.input} />
      <ContentSlotPanel key={`${span.spanId}-output`} api={api} projectId={projectId} traceId={traceId} spanId={span.spanId} slot="output" availability={span.contentAvailability.output} />
      <ContentSlotPanel key={`${span.spanId}-stackTrace`} api={api} projectId={projectId} traceId={traceId} spanId={span.spanId} slot="stackTrace" availability={span.contentAvailability.stackTrace} />
    </section>
  </aside>;
}

function statusCode(span: SpanDetail) { return typeof span.status?.code === "string" ? span.status.code : "UNSET"; }
function duration(span: SpanDetail) { return span.endedAt ? `${Math.max(0, Date.parse(span.endedAt) - Date.parse(span.startedAt))} ms` : "In progress"; }
function formatUnknown(value: unknown) { return typeof value === "string" ? value : JSON.stringify(value); }
