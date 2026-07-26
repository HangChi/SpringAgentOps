import { useInfiniteQuery } from "@tanstack/react-query";
import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import type { TraceApi, TraceListItem, TraceListParameters } from "../../shared/api/trace-api";
import { useI18n } from "../../shared/i18n/I18nProvider";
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
  const { t } = useI18n();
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
          <p className="breadcrumb mono">{t("list.project")} / {projectId}</p>
          <h1 id="trace-list-heading">{t("list.title")}</h1>
          <p>{t("list.subtitle")}</p>
        </div>
        <div className="window-stamp">
          <span>{t("list.windowLabel")}</span>
          <strong>{t("list.windowValue")}</strong>
        </div>
      </section>

      <form className="filter-panel" onSubmit={apply} aria-label={t("filters.label")}>
        <label>{t("filters.from")}<input name="from" type="text" placeholder="2026-07-20T00:00:00Z" value={form.from} onChange={(e) => setForm({ ...form, from: e.target.value })} /></label>
        <label>{t("filters.to")}<input name="to" type="text" placeholder={t("filters.now")} value={form.to} onChange={(e) => setForm({ ...form, to: e.target.value })} /></label>
        <label>{t("filters.status")}<select value={form.status} onChange={(e) => setForm({ ...form, status: e.target.value })}><option value="">{t("filters.anyStatus")}</option><option value="ERROR">{t("status.error")}</option><option value="OK">{t("status.ok")}</option><option value="UNSET">{t("status.unset")}</option></select></label>
        <label>{t("filters.environment")}<input value={form.environment} onChange={(e) => setForm({ ...form, environment: e.target.value })} /></label>
        <label>{t("filters.service")}<input value={form.serviceName} onChange={(e) => setForm({ ...form, serviceName: e.target.value })} /></label>
        <label>{t("filters.agent")}<input value={form.agent} onChange={(e) => setForm({ ...form, agent: e.target.value })} /></label>
        <label>{t("filters.model")}<input value={form.model} onChange={(e) => setForm({ ...form, model: e.target.value })} /></label>
        <label>{t("filters.tool")}<input value={form.tool} onChange={(e) => setForm({ ...form, tool: e.target.value })} /></label>
        <label>{t("filters.minimumLatency")}<input type="number" min="0" value={form.minDurationMs} onChange={(e) => setForm({ ...form, minDurationMs: e.target.value })} /><span className="input-unit">ms</span></label>
        <label>{t("filters.traceId")}<input className="mono" value={form.traceId} onChange={(e) => setForm({ ...form, traceId: e.target.value })} /></label>
        <button className="primary-action" type="submit">{t("filters.apply")}</button>
      </form>

      {query.isPending ? <LoadingRows /> : null}
      {query.isError ? <QueryError error={query.error} onRetry={() => query.refetch()} /> : null}
      {!query.isPending && !query.isError && items.length === 0 ? (
        <section className="empty-state">
          <span className="empty-signal" aria-hidden="true" />
          <p className="eyebrow">{t("empty.signal")}</p>
          <h2>{t(filtered ? "empty.filteredTitle" : "empty.windowTitle")}</h2>
          <p>{t(filtered ? "empty.filteredBody" : "empty.windowBody")}</p>
        </section>
      ) : null}
      {items.length > 0 ? (
        <section className="results-panel" aria-label={t("results.label")}>
          <div className="result-meta"><strong>{t("results.count", { count: items.length })}</strong><span>{t("results.order")}</span></div>
          <div className="table-scroll">
            <table>
              <thead><tr><th>{t("results.started")}</th><th>{t("results.serviceTrace")}</th><th>{t("results.agent")}</th><th>{t("results.status")}</th><th>{t("results.latency")}</th><th>{t("results.tokens")}</th><th>{t("results.cost")}</th></tr></thead>
              <tbody>{items.map((item) => <TraceRow key={item.traceId} item={item} projectId={projectId} />)}</tbody>
            </table>
          </div>
          {query.hasNextPage ? <button className="next-page" disabled={query.isFetchingNextPage} onClick={() => query.fetchNextPage()}>{t(query.isFetchingNextPage ? "results.loadingMore" : "results.loadMore")}</button> : null}
        </section>
      ) : null}
    </main>
  );
}

function TraceRow({ item, projectId }: { item: TraceListItem; projectId: string }) {
  const { formatDate, formatNumber, t } = useI18n();
  return <tr>
    <td className="mono time-cell">{formatDate(item.startedAt)}</td>
    <td><Link className="trace-link" to={`/projects/${encodeURIComponent(projectId)}/traces/${item.traceId}`}><strong>{item.serviceName ?? t("results.unknownService")}</strong><span className="mono">{item.traceId}</span></Link></td>
    <td>{item.agent ?? "—"}</td>
    <td><Status status={item.status} /></td>
    <td className="mono">{formatDuration(item.durationMs)}</td>
    <td className="mono numeric">{formatNumber(item.tokenCount)}</td>
    <td className="mono cost">{item.estimatedCost == null ? "—" : `$${item.estimatedCost.toFixed(4)}`}</td>
  </tr>;
}

function Status({ status }: { status?: string | null }) {
  const value = status ?? "UNSET";
  const { t } = useI18n();
  const key = value === "OK" ? "status.ok" : value === "ERROR" ? "status.error" : "status.unset";
  return <span className={`status status-${value.toLowerCase()}`}><span aria-hidden="true" />{t(key)}</span>;
}

function LoadingRows() {
  const { t } = useI18n();
  return <section className="loading-panel" aria-label={t("loading.traces")} aria-busy="true"><div /><div /><div /><span className="sr-only">{t("loading.traces")}</span></section>;
}

function formatDuration(milliseconds: number) {
  return milliseconds >= 1_000 ? `${(milliseconds / 1_000).toFixed(2)} s` : `${milliseconds} ms`;
}
