import { useInfiniteQuery } from "@tanstack/react-query";
import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import type { TraceApi, TraceListItem, TraceListParameters } from "../../shared/api/trace-api";
import { QueryError } from "../../shared/ui/QueryError";

const FILTER_NAMES = [
  "from", "to", "status", "environment", "serviceName", "agent", "model", "tool", "minDurationMs", "traceId",
] as const;

type FilterName = typeof FILTER_NAMES[number];
type FormState = Record<FilterName, string>;

function fromSearch(search: URLSearchParams): FormState {
  return Object.fromEntries(FILTER_NAMES.map((name) => [name, search.get(name) ?? ""])) as FormState;
}

function toParameters(state: FormState, cursor?: string): TraceListParameters {
  const result: TraceListParameters = { limit: 50 };
  for (const name of FILTER_NAMES) {
    const value = state[name].trim();
    if (!value) continue;
    if (name === "minDurationMs") result.minDurationMs = Number(value);
    else result[name] = value;
  }
  if (cursor) result.cursor = cursor;
  return result;
}

export function TraceListPage({ api }: { api: TraceApi }) {
  const { projectId = "" } = useParams();
  const [search] = useSearchParams();
  const navigate = useNavigate();
  const searchKey = search.toString();
  const urlState = fromSearch(search);
  const [form, setForm] = useState<FormState>(urlState);

  useEffect(() => setForm(fromSearch(new URLSearchParams(searchKey))), [searchKey]);

  const query = useInfiniteQuery({
    queryKey: ["traces", projectId, searchKey],
    initialPageParam: undefined as string | undefined,
    queryFn: ({ pageParam, signal }) => api.listTraces(projectId, toParameters(urlState, pageParam), signal),
    getNextPageParam: (lastPage) => lastPage.nextCursor ?? undefined,
  });

  const items = query.data?.pages.flatMap((page) => page.items) ?? [];
  const filtered = FILTER_NAMES.some((name) => urlState[name] !== "");

  function apply(event: FormEvent) {
    event.preventDefault();
    const next = new URLSearchParams();
    FILTER_NAMES.forEach((name) => {
      const value = form[name].trim();
      if (value) next.set(name, value);
    });
    navigate({ search: next.toString() }, { replace: true });
  }

  return (
    <main id="main-content" className="page-shell">
      <section className="page-intro" aria-labelledby="trace-list-heading">
        <div>
          <p className="breadcrumb mono">Project / {projectId}</p>
          <h1 id="trace-list-heading">Trace signals</h1>
          <p>Find the execution that failed, then follow its time path.</p>
        </div>
        <div className="window-stamp">
          <span>Default window</span>
          <strong>Last 24 hours</strong>
        </div>
      </section>

      <form className="filter-panel" onSubmit={apply} aria-label="Trace filters">
        <label>From UTC<input name="from" type="text" placeholder="2026-07-20T00:00:00Z" value={form.from} onChange={(e) => setForm({ ...form, from: e.target.value })} /></label>
        <label>To UTC<input name="to" type="text" placeholder="Now" value={form.to} onChange={(e) => setForm({ ...form, to: e.target.value })} /></label>
        <label>Status<select value={form.status} onChange={(e) => setForm({ ...form, status: e.target.value })}><option value="">Any status</option><option>ERROR</option><option>OK</option><option>UNSET</option></select></label>
        <label>Environment<input value={form.environment} onChange={(e) => setForm({ ...form, environment: e.target.value })} /></label>
        <label>Service<input value={form.serviceName} onChange={(e) => setForm({ ...form, serviceName: e.target.value })} /></label>
        <label>Agent<input value={form.agent} onChange={(e) => setForm({ ...form, agent: e.target.value })} /></label>
        <label>Model<input value={form.model} onChange={(e) => setForm({ ...form, model: e.target.value })} /></label>
        <label>Tool<input value={form.tool} onChange={(e) => setForm({ ...form, tool: e.target.value })} /></label>
        <label>Minimum latency<input type="number" min="0" value={form.minDurationMs} onChange={(e) => setForm({ ...form, minDurationMs: e.target.value })} /><span className="input-unit">ms</span></label>
        <label>Trace ID<input className="mono" value={form.traceId} onChange={(e) => setForm({ ...form, traceId: e.target.value })} /></label>
        <button className="primary-action" type="submit">Apply filters</button>
      </form>

      {query.isPending ? <LoadingRows /> : null}
      {query.isError ? <QueryError error={query.error} onRetry={() => query.refetch()} /> : null}
      {!query.isPending && !query.isError && items.length === 0 ? (
        <section className="empty-state">
          <span className="empty-signal" aria-hidden="true" />
          <p className="eyebrow">No signal returned</p>
          <h2>{filtered ? "No traces match these filters" : "No traces in this window"}</h2>
          <p>{filtered ? "Clear a filter or widen the time window." : "Widen the time window or verify that trace ingestion is connected."}</p>
        </section>
      ) : null}
      {items.length > 0 ? (
        <section className="results-panel" aria-label="Trace results">
          <div className="result-meta"><strong>{items.length} traces</strong><span>Newest signal first</span></div>
          <div className="table-scroll">
            <table>
              <thead><tr><th>Started</th><th>Service / trace</th><th>Agent</th><th>Status</th><th>Latency</th><th>Tokens</th><th>Cost</th></tr></thead>
              <tbody>{items.map((item) => <TraceRow key={item.traceId} item={item} projectId={projectId} />)}</tbody>
            </table>
          </div>
          {query.hasNextPage ? <button className="next-page" disabled={query.isFetchingNextPage} onClick={() => query.fetchNextPage()}>{query.isFetchingNextPage ? "Loading…" : "Load next 50 traces"}</button> : null}
        </section>
      ) : null}
    </main>
  );
}

function TraceRow({ item, projectId }: { item: TraceListItem; projectId: string }) {
  return <tr>
    <td className="mono time-cell">{formatTime(item.startedAt)}</td>
    <td><Link className="trace-link" to={`/projects/${encodeURIComponent(projectId)}/traces/${item.traceId}`}><strong>{item.serviceName ?? "Unknown service"}</strong><span className="mono">{item.traceId}</span></Link></td>
    <td>{item.agent ?? "—"}</td>
    <td><Status status={item.status} /></td>
    <td className="mono">{formatDuration(item.durationMs)}</td>
    <td className="mono numeric">{item.tokenCount.toLocaleString("en-US")}</td>
    <td className="mono cost">{item.estimatedCost == null ? "—" : `$${item.estimatedCost.toFixed(4)}`}</td>
  </tr>;
}

function Status({ status }: { status?: string | null }) {
  const value = status ?? "UNSET";
  return <span className={`status status-${value.toLowerCase()}`}><span aria-hidden="true" />{value}</span>;
}

function LoadingRows() {
  return <section className="loading-panel" aria-label="Loading traces" aria-busy="true"><div /><div /><div /><span className="sr-only">Loading traces</span></section>;
}

function formatTime(value: string) {
  return new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "medium", timeZone: "UTC" }).format(new Date(value));
}

function formatDuration(milliseconds: number) {
  return milliseconds >= 1_000 ? `${(milliseconds / 1_000).toFixed(2)} s` : `${milliseconds} ms`;
}
