import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";

import { useProject } from "../../app/project-context";
import { useI18n } from "../../shared/i18n/I18nProvider";
import { DataTable } from "../../shared/ui/DataTable";
import { Dialog } from "../../shared/ui/Dialog";
import { PageState } from "../../shared/ui/PageState";
import { StatusBadge } from "../../shared/ui/StatusBadge";
import { createDatasetApi, datasetKeys, type DatasetApi, type DatasetFilters } from "./dataset-api";
import { DatasetForm, type DatasetFormValue } from "./DatasetForm";

const defaultApi = createDatasetApi();

export function DatasetListPage({ api = defaultApi }: { api?: DatasetApi }) {
  const { projectSlug } = useProject();
  const { formatDate, t } = useI18n();
  const [search, setSearch] = useSearchParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const filters: DatasetFilters = {
    query: search.get("query") || undefined,
    status: (search.get("status") as DatasetFilters["status"]) || "ACTIVE",
    cursor: search.get("cursor") || undefined,
    limit: 50,
  };
  const [filterDraft, setFilterDraft] = useState({ query: filters.query ?? "", status: filters.status ?? "ACTIVE" });
  const [creating, setCreating] = useState(false);
  const [form, setForm] = useState<DatasetFormValue>({ name: "", description: "" });
  const list = useQuery({
    queryKey: datasetKeys.list(projectSlug, filters),
    queryFn: ({ signal }) => api.list(projectSlug, filters, signal),
  });
  const create = useMutation({
    mutationFn: () => api.create(projectSlug, { name: form.name.trim(), description: form.description.trim() || null }),
    onSuccess: async (dataset) => {
      await queryClient.invalidateQueries({ queryKey: datasetKeys.all(projectSlug) });
      setCreating(false);
      navigate(`/projects/${encodeURIComponent(projectSlug)}/datasets/${dataset.id}`);
    },
  });

  useEffect(() => {
    setFilterDraft({ query: filters.query ?? "", status: filters.status ?? "ACTIVE" });
  }, [filters.query, filters.status]);

  function applyFilters(event: FormEvent) {
    event.preventDefault();
    const next = new URLSearchParams();
    if (filterDraft.query.trim()) next.set("query", filterDraft.query.trim());
    if (filterDraft.status && filterDraft.status !== "ACTIVE") next.set("status", filterDraft.status);
    setSearch(next, { replace: true });
  }

  return <main id="main-content" className="page-shell entity-page">
    <section className="page-intro" aria-labelledby="datasets-heading"><div><p className="breadcrumb mono">{t("dataset.project")} / {projectSlug}</p><h1 id="datasets-heading">{t("dataset.title")}</h1><p>{t("dataset.subtitle")}</p></div><button className="primary-action" onClick={() => setCreating(true)}>{t("dataset.create")}</button></section>
    <form className="entity-filter" aria-label={t("dataset.title")} onSubmit={applyFilters}>
      <label>{t("dataset.search")}<input value={filterDraft.query} onChange={(event) => setFilterDraft({ ...filterDraft, query: event.target.value })} placeholder={t("dataset.searchPlaceholder")} /></label>
      <label>{t("dataset.status")}<select value={filterDraft.status} onChange={(event) => setFilterDraft({ ...filterDraft, status: event.target.value as NonNullable<DatasetFilters["status"]> })}><option value="ACTIVE">{t("dataset.active")}</option><option value="ARCHIVED">{t("dataset.archived")}</option><option value="ALL">{t("dataset.allStatuses")}</option></select></label>
      <button className="secondary-action" type="submit">{t("dataset.applyFilters")}</button>
    </form>
    {list.isPending ? <PageState kind="loading" title={t("dataset.loading")} /> : null}
    {list.isError ? <PageState kind="error" title={t("dataset.errorTitle")} body={t("dataset.errorBody")} action={<button className="primary-action" onClick={() => list.refetch()}>{t("dataset.retry")}</button>} /> : null}
    {list.data?.items.length === 0 ? <PageState kind="empty" title={t("dataset.emptyTitle")} body={t("dataset.emptyBody")} /> : null}
    {list.data && list.data.items.length > 0 ? <section className="entity-panel" aria-label={t("dataset.title")}>
      <div className="result-meta"><strong>{t("dataset.count", { count: list.data.items.length })}</strong><span>{t("dataset.updatedFirst")}</span></div>
      <DataTable label={t("dataset.title")}><thead><tr><th>{t("dataset.name")}</th><th>{t("dataset.status")}</th><th>{t("dataset.latestVersion")}</th><th>{t("dataset.updated")}</th></tr></thead><tbody>{list.data.items.map((dataset) => <tr key={dataset.id}><td><Link className="data-link" to={`/projects/${encodeURIComponent(projectSlug)}/datasets/${dataset.id}`}>{dataset.name}</Link><small className="table-secondary">{dataset.description || t("dataset.noDescription")}</small></td><td><StatusBadge tone={dataset.status === "ACTIVE" ? "success" : "neutral"}>{t(dataset.status === "ACTIVE" ? "dataset.active" : "dataset.archived")}</StatusBadge></td><td className="mono">{dataset.latestVersion === 0 ? "—" : `v${dataset.latestVersion}`}</td><td className="mono time-cell">{formatDate(dataset.updatedAt)}</td></tr>)}</tbody></DataTable>
      {list.data.nextCursor ? <button className="next-page" onClick={() => { const next = new URLSearchParams(search); next.set("cursor", list.data.nextCursor!); setSearch(next); }}>{t("dataset.loadMore")}</button> : null}
    </section> : null}
    <Dialog open={creating} title={t("dataset.create")} description={t("dataset.createDescription")} onClose={() => setCreating(false)}>
      <DatasetForm value={form} onChange={setForm} submitLabel={t("dataset.createSubmit")} busy={create.isPending} error={create.isError ? t("dataset.createError") : undefined} onSubmit={(event) => { event.preventDefault(); create.mutate(); }} />
      <button className="secondary-action" onClick={() => setCreating(false)}>{t("dataset.cancel")}</button>
    </Dialog>
  </main>;
}
