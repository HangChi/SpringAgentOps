import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { useProject } from "../../app/project-context";
import { PageState } from "../../shared/ui/PageState";
import { createEvaluationApi, evaluationKeys, type EvaluationApi } from "./evaluation-api";
import { emptySuiteForm, SuiteForm, suiteCommand, type SuiteFormValue } from "./SuiteForm";

const defaultApi = createEvaluationApi();
export function SuiteDetailPage({ api = defaultApi }: { api?: EvaluationApi }) {
  const { projectSlug } = useProject(); const { suiteId = "" } = useParams(); const navigate = useNavigate(); const queryClient = useQueryClient(); const [form, setForm] = useState<SuiteFormValue>(emptySuiteForm);
  const suite = useQuery({ queryKey: evaluationKeys.suite(projectSlug, suiteId), queryFn: ({ signal }) => api.getSuite(projectSlug, suiteId, signal) });
  const versions = useQuery({ queryKey: evaluationKeys.publishedVersions(projectSlug), queryFn: ({ signal }) => api.listPublishedVersions(projectSlug, signal) });
  useEffect(() => { if (suite.data) setForm({ ...emptySuiteForm, name: suite.data.name, datasetVersionId: suite.data.datasetVersionId, endpoint: suite.data.endpoint, evaluatorsJson: JSON.stringify(suite.data.evaluators ?? [], null, 2), concurrency: String(suite.data.limits?.concurrency ?? 1), timeoutSeconds: String(suite.data.limits?.timeoutSeconds ?? 30), maxAttempts: String(suite.data.limits?.maxAttempts ?? 1), maxResponseBytes: String(suite.data.limits?.maxResponseBytes ?? 1048576), maxRunTokens: String(suite.data.limits?.maxRunTokens ?? 0), maxRunCostMicros: String(suite.data.limits?.maxRunCostMicros ?? 0), failureBudget: String(suite.data.limits?.failureBudget ?? 0) }); }, [suite.data]);
  const update = useMutation({ mutationFn: () => api.updateSuite(projectSlug, suiteId, suiteCommand(form)), onSuccess: () => queryClient.invalidateQueries({ queryKey: evaluationKeys.suite(projectSlug, suiteId) }) });
  const run = useMutation({ mutationFn: () => api.createRun(projectSlug, suiteId), onSuccess: (created) => navigate(`/projects/${projectSlug}/evaluation/runs/${created.id}`) });
  if (suite.isPending) return <main id="main-content" className="page-shell"><PageState kind="loading" title="Loading suite" /></main>;
  if (!suite.data) return <main id="main-content" className="page-shell"><PageState kind="error" title="Suite is unavailable" /></main>;
  return <main id="main-content" className="page-shell entity-page"><nav className="detail-breadcrumb"><Link to={`/projects/${projectSlug}/evaluation/suites`}>Suites</Link><span>/</span>{suite.data.name}</nav><section className="detail-hero"><div><p className="eyebrow">Revision {suite.data.revision}</p><h1>{suite.data.name}</h1><p>Dataset snapshot and evaluator configuration are copied into every Run.</p></div><button className="primary-action" disabled={run.isPending} onClick={() => run.mutate()}>Start run</button></section><section className="entity-panel form-panel"><SuiteForm value={form} onChange={setForm} versions={versions.data ?? []} submitLabel="Save new revision" busy={update.isPending} onSubmit={(event) => { event.preventDefault(); update.mutate(); }} /></section></main>;
}
