import { useQuery } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { useVirtualizer } from "@tanstack/react-virtual";

import type { SpanDetail, TraceApi, TraceDetail } from "../../shared/api/trace-api";
import { useI18n } from "../../shared/i18n/I18nProvider";
import { QueryError } from "../../shared/ui/QueryError";
import { ContentSlotPanel } from "./ContentSlotPanel";
import { buildSpanRows, timelinePosition } from "./span-model";

export function TraceDetailPage({ api }: { api: TraceApi }) {
  const { t } = useI18n();
  const { projectId = "", traceId = "" } = useParams();
  const query = useQuery({ queryKey: ["trace", projectId, traceId], queryFn: ({ signal }) => api.getTraceDetail(projectId, traceId, signal) });

  if (query.isPending) return <main id="main-content" className="page-shell"><section className="loading-panel" aria-label={t("loading.detail")} aria-busy="true"><div /><div /><div /></section></main>;
  if (query.isError) return <main id="main-content" className="page-shell"><QueryError error={query.error} onRetry={() => query.refetch()} /></main>;
  return <TraceDetailView api={api} projectId={projectId} detail={query.data} />;
}

function TraceDetailView({ api, projectId, detail }: { api: TraceApi; projectId: string; detail: TraceDetail }) {
  const { t } = useI18n();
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
      <div><Link className="back-link" to={`/projects/${encodeURIComponent(projectId)}/traces`}>← {t("detail.allTraces")}</Link><p className="breadcrumb mono">{detail.trace.traceId}</p><h1>{detail.trace.serviceName ?? t("detail.fallbackTitle")}</h1></div>
      <dl className="trace-summary"><div><dt>{t("detail.status")}</dt><dd>{localizedStatus(detail.trace.status, t)}</dd></div><div><dt>{t("detail.duration")}</dt><dd className="mono">{detail.trace.durationMs} ms</dd></div><div><dt>{t("detail.spans")}</dt><dd className="mono">{rows.length}</dd></div><div><dt>{t("detail.completion")}</dt><dd>{localizedCompletion(detail.completion, t)}</dd></div></dl>
    </section>
    <section className="execution-layout" aria-label={t("detail.execution")}>
      <div className="execution-field">
        <div className="execution-head"><span>{t("detail.executionTree")}</span><div role="img" aria-label={t("detail.sharedTimeline")} className="time-ruler"><i>0</i><i>25%</i><i>50%</i><i>75%</i><i>100%</i></div></div>
        <div ref={scroller} className="span-scroll" role="tree" aria-label={t("detail.spanTree")}>
          <div className="span-canvas" style={{ height: rows.length > 100 ? virtual.getTotalSize() : rows.length * 46 }}>
            {visible.map(({ row, index, start }) => {
              const span = row.span;
              const position = timelinePosition(span.startedAt, span.endedAt, rootStart, rootEnd);
              const selectedRow = span.spanId === selectedId;
              const ancestor = ancestors.has(span.spanId);
              const spanName = span.name ?? span.type;
              return <div key={span.spanId} className={`span-row ${selectedRow ? "is-selected" : ""} ${ancestor ? "is-ancestor" : ""}`} style={{ transform: `translateY(${start}px)` }}>
                <button ref={(node) => { if (node) buttons.current.set(span.spanId, node); }} role="treeitem" aria-level={row.depth + 1} aria-selected={selectedRow} tabIndex={selectedRow ? 0 : -1} className="tree-node" style={{ paddingInlineStart: `${14 + row.visualDepth * 18}px` }} onClick={() => select(span.spanId)} onKeyDown={(event) => onTreeKey(index, event.key)}>
                  <span className={`span-kind kind-${span.type.toLowerCase()}`} aria-hidden="true">{span.type.slice(0, 1)}</span><span><strong>{spanName}</strong><small>{span.type}{row.diagnostic ? ` · ${t("detail.orphanShort")}` : ""}</small></span>
                </button>
                <button className="waterfall-track" aria-label={t("detail.selectWaterfall", { name: spanName })} onClick={() => select(span.spanId)} tabIndex={-1}>
                  <span className="time-spine" aria-hidden="true" />
                  <span className={`waterfall-bar status-bar-${statusCode(span).toLowerCase()}`} style={{ left: `${position.left}%`, width: `${position.width}%` }}><i>{duration(span, t("detail.inProgress"))}</i></span>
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
  const { t } = useI18n();
  const attributes = Object.entries(span.attributes ?? {});
  const model = span.attributes?.["gen_ai.request.model"];
  const tool = span.attributes?.["gen_ai.tool.name"];
  const errorMessage = statusCode(span) === "ERROR"
    ? (typeof span.status?.message === "string" ? span.status.message : t("inspector.errorFallback"))
    : null;
  return <aside className={`inspector ${open ? "is-open" : ""}`} aria-label={t("inspector.label")}>
    <button className="inspector-close" type="button" aria-label={t("inspector.close")} onClick={onClose}>{t("inspector.close")}</button>
    <p className="inspector-mobile-label">{t("inspector.selected")}</p>
    <div className="inspector-title"><span className={`span-kind kind-${span.type.toLowerCase()}`} aria-hidden="true">{span.type.slice(0, 1)}</span><div><p className="eyebrow">{t("inspector.spanKind", { type: span.type })}</p><h2>{span.name ?? span.type}</h2></div></div>
    {diagnostic ? <p className="diagnostic"><strong>{t("inspector.orphanTitle")}</strong>{t("inspector.orphanBody")}</p> : null}
    <dl className="inspector-facts"><div><dt>{t("detail.status")}</dt><dd>{localizedStatus(statusCode(span), t)}</dd></div><div><dt>{t("inspector.started")}</dt><dd className="mono">{span.startedAt}</dd></div><div><dt>{t("detail.duration")}</dt><dd className="mono">{duration(span, t("detail.inProgress"))}</dd></div>{model != null ? <div><dt>{t("inspector.model")}</dt><dd className="mono">{String(model)}</dd></div> : null}{tool != null ? <div><dt>{t("inspector.tool")}</dt><dd className="mono">{String(tool)}</dd></div> : null}</dl>
    {errorMessage ? <section className="error-block"><h3>{t("inspector.error")}</h3><p>{errorMessage}</p></section> : null}
    <section className="attribute-block"><h3>{t("inspector.attributes")} <span>{attributes.length}</span></h3>{attributes.length ? <dl>{attributes.map(([key, value]) => <div key={key}><dt className="mono">{key}</dt><dd className="mono">{formatUnknown(value)}</dd></div>)}</dl> : <p>{t("inspector.noAttributes")}</p>}</section>
    <section className="content-block"><h3>{t("inspector.capturedContent")}</h3><p className="privacy-note">{t("inspector.privacy")}</p>
      <ContentSlotPanel key={`${span.spanId}-input`} api={api} projectId={projectId} traceId={traceId} spanId={span.spanId} slot="input" availability={span.contentAvailability.input} />
      <ContentSlotPanel key={`${span.spanId}-output`} api={api} projectId={projectId} traceId={traceId} spanId={span.spanId} slot="output" availability={span.contentAvailability.output} />
      <ContentSlotPanel key={`${span.spanId}-stackTrace`} api={api} projectId={projectId} traceId={traceId} spanId={span.spanId} slot="stackTrace" availability={span.contentAvailability.stackTrace} />
    </section>
  </aside>;
}

function statusCode(span: SpanDetail) { return typeof span.status?.code === "string" ? span.status.code : "UNSET"; }
function duration(span: SpanDetail, inProgress: string) { return span.endedAt ? `${Math.max(0, Date.parse(span.endedAt) - Date.parse(span.startedAt))} ms` : inProgress; }
function formatUnknown(value: unknown) { return typeof value === "string" ? value : JSON.stringify(value); }

function localizedStatus(status: string | null | undefined, t: ReturnType<typeof useI18n>["t"]) {
  return status === "OK" ? t("status.ok") : status === "ERROR" ? t("status.error") : t("status.unset");
}

function localizedCompletion(completion: string, t: ReturnType<typeof useI18n>["t"]) {
  return completion === "COMPLETE" ? t("detail.complete") : completion === "PARTIAL" ? t("detail.partial") : completion;
}
