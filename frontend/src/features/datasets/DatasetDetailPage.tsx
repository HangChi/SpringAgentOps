import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import { useProject } from "../../app/project-context";
import { ApiProblemError } from "../../shared/api/problem";
import { useI18n } from "../../shared/i18n/I18nProvider";
import { Dialog } from "../../shared/ui/Dialog";
import { PageState } from "../../shared/ui/PageState";
import { StatusBadge } from "../../shared/ui/StatusBadge";
import { createDatasetApi, datasetKeys, type DatasetApi } from "./dataset-api";
import { DatasetCasesEditor, validateJsonl } from "./DatasetCasesEditor";
import { DatasetForm, type DatasetFormValue } from "./DatasetForm";

const defaultApi = createDatasetApi();

export function DatasetDetailPage({ api = defaultApi }: { api?: DatasetApi }) {
  const { projectSlug } = useProject();
  const { t } = useI18n();
  const { datasetId = "" } = useParams();
  const [search, setSearch] = useSearchParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const dataset = useQuery({ queryKey: datasetKeys.detail(projectSlug, datasetId), queryFn: ({ signal }) => api.get(projectSlug, datasetId, signal) });
  const versions = useQuery({ queryKey: datasetKeys.versions(projectSlug, datasetId), queryFn: ({ signal }) => api.versions(projectSlug, datasetId, signal) });
  const requestedNumber = Number(search.get("version"));
  const selected = versions.data?.find((version) => version.number === requestedNumber)
    ?? versions.data?.at(-1);
  const exported = useQuery({
    queryKey: datasetKeys.export(projectSlug, datasetId, selected?.number ?? 0),
    queryFn: ({ signal }) => api.exportVersion(projectSlug, datasetId, selected!.number, signal),
    enabled: Boolean(selected),
  });
  const [jsonl, setJsonl] = useState("");
  const [downloadUrl, setDownloadUrl] = useState<string>();
  const [editing, setEditing] = useState(false);
  const [editForm, setEditForm] = useState<DatasetFormValue>({ name: "", description: "" });
  const [copying, setCopying] = useState(false);
  const [copyForm, setCopyForm] = useState<DatasetFormValue>({ name: "", description: "" });
  const [archiving, setArchiving] = useState(false);
  const [publishing, setPublishing] = useState(false);

  useEffect(() => { setJsonl(exported.data ?? ""); }, [exported.data, selected?.number]);
  useEffect(() => {
    if (exported.data == null) { setDownloadUrl(undefined); return; }
    const blob = new Blob([exported.data], { type: "application/x-ndjson;version=1" });
    if (typeof URL.createObjectURL !== "function") {
      setDownloadUrl(`data:application/x-ndjson;charset=utf-8,${encodeURIComponent(exported.data)}`);
      return;
    }
    const objectUrl = URL.createObjectURL(blob);
    setDownloadUrl(objectUrl);
    return () => URL.revokeObjectURL(objectUrl);
  }, [exported.data]);

  const refresh = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: datasetKeys.detail(projectSlug, datasetId) }),
      queryClient.invalidateQueries({ queryKey: datasetKeys.versions(projectSlug, datasetId) }),
      queryClient.invalidateQueries({ queryKey: datasetKeys.all(projectSlug) }),
    ]);
  };
  const update = useMutation({ mutationFn: () => api.update(projectSlug, datasetId, { name: editForm.name.trim(), description: editForm.description.trim() || null }), onSuccess: async () => { await refresh(); setEditing(false); } });
  const archive = useMutation({ mutationFn: () => api.archive(projectSlug, datasetId), onSuccess: async () => { await refresh(); setArchiving(false); } });
  const copy = useMutation({ mutationFn: () => api.copy(projectSlug, datasetId, { name: copyForm.name.trim(), description: copyForm.description.trim() || null, sourceVersion: selected?.state === "PUBLISHED" ? selected.number : null }), onSuccess: async (created) => { await queryClient.invalidateQueries({ queryKey: datasetKeys.all(projectSlug) }); navigate(`/projects/${encodeURIComponent(projectSlug)}/datasets/${created.id}`); } });
  const save = useMutation({
    mutationFn: () => selected ? api.replaceDraft(projectSlug, datasetId, selected.number, jsonl) : api.importVersion(projectSlug, datasetId, jsonl),
    onSuccess: async (version) => { await refresh(); const next = new URLSearchParams(search); next.set("version", String(version.number)); setSearch(next, { replace: true }); },
  });
  const publish = useMutation({ mutationFn: () => api.publish(projectSlug, datasetId, selected!.number), onSuccess: async () => { await refresh(); setPublishing(false); } });

  if (dataset.isPending || versions.isPending) return <main id="main-content" className="page-shell"><PageState kind="loading" title={t("dataset.detailLoading")} /></main>;
  if (dataset.isError || versions.isError) return <main id="main-content" className="page-shell"><PageState kind="error" title={t("dataset.detailErrorTitle")} body={t("dataset.detailErrorBody")} action={<button className="primary-action" onClick={() => { dataset.refetch(); versions.refetch(); }}>{t("dataset.detailRetry")}</button>} /></main>;
  const value = dataset.data;
  const immutable = selected?.state === "PUBLISHED" || value.status === "ARCHIVED";
  const feedback = validateJsonl(jsonl);
  const mutationError = save.error instanceof ApiProblemError ? save.error.problem : null;

  return <main id="main-content" className="page-shell entity-page dataset-detail">
    <nav className="detail-breadcrumb" aria-label="Breadcrumb"><Link to={`/projects/${encodeURIComponent(projectSlug)}/datasets`}>{t("dataset.title")}</Link><span>/</span><span>{value.name}</span></nav>
    <section className="detail-hero"><div><div className="detail-title-line"><h1>{value.name}</h1><StatusBadge tone={value.status === "ACTIVE" ? "success" : "neutral"}>{t(value.status === "ACTIVE" ? "dataset.active" : "dataset.archived")}</StatusBadge></div><p>{value.description || t("dataset.noDatasetDescription")}</p><span className="mono entity-id">{value.id}</span></div><div className="detail-actions"><button className="secondary-action" onClick={() => { setEditForm({ name: value.name, description: value.description ?? "" }); setEditing(true); }} disabled={value.status === "ARCHIVED"}>{t("dataset.editMetadata")}</button><button className="secondary-action" onClick={() => { setCopyForm({ name: `${value.name} copy`, description: value.description ?? "" }); setCopying(true); }} disabled={!versions.data.some((version) => version.state === "PUBLISHED")}>{t("dataset.copy")}</button><button className="danger-action" onClick={() => setArchiving(true)} disabled={value.status === "ARCHIVED"}>{t("dataset.archive")}</button></div></section>

    <section className="version-workspace" aria-labelledby="versions-heading">
      <header className="workspace-heading"><div><p className="eyebrow">{t("dataset.workflow")}</p><h2 id="versions-heading">{t("dataset.casesTitle")}</h2></div><div className="version-tabs" role="list" aria-label={t("dataset.latestVersion")}>{versions.data.map((version) => <button key={version.id} role="listitem" className={version.number === selected?.number ? "active" : ""} onClick={() => { const next = new URLSearchParams(search); next.set("version", String(version.number)); setSearch(next); }}>{`v${version.number}`}</button>)}{versions.data.length === 0 ? <span>{t("dataset.noVersions")}</span> : null}</div></header>
      <div className="version-summary"><div><span>{t("dataset.selectedSnapshot")}</span><strong className="mono">{selected ? `v${selected.number}` : t("dataset.newDraft")}</strong></div><div><span>{t("dataset.state")}</span>{selected ? <StatusBadge tone={selected.state === "PUBLISHED" ? "success" : "warning"}>{t(selected.state === "PUBLISHED" ? "dataset.published" : "dataset.draft")}</StatusBadge> : <StatusBadge tone="info">{t("dataset.unsaved")}</StatusBadge>}</div><div><span>{t("dataset.cases")}</span><strong className="mono">{selected?.caseCount ?? 0}</strong></div>{selected ? <a className="secondary-action export-link" href={downloadUrl ?? "#"} aria-disabled={!downloadUrl} download={`dataset-${datasetId}-v${selected.number}.jsonl`} onClick={(event) => { if (!downloadUrl) event.preventDefault(); }}>{t("dataset.export")}</a> : <span className="mono">{t("dataset.noVersion")}</span>}</div>
      {exported.isPending && selected ? <PageState kind="loading" title={t("dataset.loadingCases")} /> : <DatasetCasesEditor value={jsonl} onChange={setJsonl} readOnly={immutable} />}
      {mutationError?.fields.length ? <ul className="server-feedback">{mutationError.fields.map((field) => <li key={`${field.path}:${field.message}`}><strong>{field.path}</strong> {field.message}</li>)}</ul> : null}
      {!immutable ? <div className="workspace-actions"><button className="primary-action" disabled={save.isPending || feedback.length > 0 || !jsonl.trim()} onClick={() => save.mutate()}>{t(selected ? "dataset.saveCases" : "dataset.importDraft")}</button>{selected ? <button className="secondary-action" onClick={() => setPublishing(true)}>{t("dataset.publishVersion")}</button> : null}<span>{feedback.length > 0 ? t("dataset.validationIssues", { count: feedback.length }) : t("dataset.readyValidation")}</span></div> : <p className="immutable-note">{t("dataset.immutableNote")}</p>}
    </section>

    <Dialog open={editing} title={t("dataset.editTitle")} onClose={() => setEditing(false)}><DatasetForm value={editForm} onChange={setEditForm} submitLabel={t("dataset.saveMetadata")} busy={update.isPending} error={update.isError ? t("dataset.metadataError") : undefined} onSubmit={(event) => { event.preventDefault(); update.mutate(); }} /><button className="secondary-action" onClick={() => setEditing(false)}>{t("dataset.cancel")}</button></Dialog>
    <Dialog open={copying} title={t("dataset.copyTitle")} description={t("dataset.copyDescription")} onClose={() => setCopying(false)}><DatasetForm value={copyForm} onChange={setCopyForm} submitLabel={t("dataset.copySubmit")} busy={copy.isPending} error={copy.isError ? t("dataset.copyError") : undefined} onSubmit={(event) => { event.preventDefault(); copy.mutate(); }} /><button className="secondary-action" onClick={() => setCopying(false)}>{t("dataset.cancel")}</button></Dialog>
    <Dialog open={archiving} title={t("dataset.archiveTitle")} description={t("dataset.archiveDescription")} onClose={() => setArchiving(false)}><button className="danger-action" disabled={archive.isPending} onClick={() => archive.mutate()}>{t("dataset.archiveSubmit")}</button><button className="secondary-action" onClick={() => setArchiving(false)}>{t("dataset.cancel")}</button></Dialog>
    <Dialog open={publishing} title={t("dataset.publishTitle", { version: selected?.number ?? "" })} description={t("dataset.publishDescription")} onClose={() => setPublishing(false)}><button className="primary-action" disabled={publish.isPending} onClick={() => publish.mutate()}>{t("dataset.publishSubmit")}</button><button className="secondary-action" onClick={() => setPublishing(false)}>{t("dataset.cancel")}</button></Dialog>
  </main>;
}
