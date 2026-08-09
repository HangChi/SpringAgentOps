import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router-dom";

import { useProject } from "../../app/project-context";
import { DataTable } from "../../shared/ui/DataTable";
import { Dialog } from "../../shared/ui/Dialog";
import { PageState } from "../../shared/ui/PageState";
import { createEvaluationApi, evaluationKeys, type EvaluationApi } from "./evaluation-api";
import { emptySuiteForm, SuiteForm, suiteCommand, type SuiteFormValue } from "./SuiteForm";

const defaultApi = createEvaluationApi();

export function SuiteListPage({ api = defaultApi }: { api?: EvaluationApi }) {
  const { projectSlug } = useProject(); const queryClient = useQueryClient();
  const [open, setOpen] = useState(false); const [created, setCreated] = useState(false); const [form, setForm] = useState<SuiteFormValue>(emptySuiteForm);
  const suites = useQuery({ queryKey: evaluationKeys.suites(projectSlug), queryFn: ({ signal }) => api.listSuites(projectSlug, undefined, undefined, signal) });
  const versions = useQuery({ queryKey: evaluationKeys.publishedVersions(projectSlug), queryFn: ({ signal }) => api.listPublishedVersions(projectSlug, signal) });
  const create = useMutation({ mutationFn: () => api.createSuite(projectSlug, suiteCommand(form)), onSuccess: async () => { await queryClient.invalidateQueries({ queryKey: evaluationKeys.all(projectSlug) }); setOpen(false); setCreated(true); setForm(emptySuiteForm); } });
  return <main id="main-content" className="page-shell entity-page"><section className="page-intro"><div><p className="breadcrumb mono">Project / {projectSlug}</p><h1>Evaluation suites</h1><p>Version agent endpoints, datasets, evaluators, and hard run limits as one reproducible definition.</p></div><button className="primary-action" onClick={() => setOpen(true)}>Create suite</button></section>
    {created ? <div className="success-banner" role="status">Suite created</div> : null}
    {suites.isPending ? <PageState kind="loading" title="Loading suites" /> : suites.data?.items.length === 0 ? <PageState kind="empty" title="No evaluation suites" body="Create a suite from a published Dataset version." /> : null}
    {suites.data?.items.length ? <section className="entity-panel"><DataTable label="Evaluation suites"><thead><tr><th>Name</th><th>Revision</th><th>Endpoint</th><th>Evaluators</th></tr></thead><tbody>{suites.data.items.map((suite) => <tr key={suite.id}><td><Link className="data-link" to={`/projects/${projectSlug}/evaluation/suites/${suite.id}`}>{suite.name}</Link></td><td className="mono">r{suite.revision}</td><td className="mono">{suite.endpoint}</td><td>{(suite.evaluators?.length ?? 0) + suite.evaluatorRefs.length}</td></tr>)}</tbody></DataTable></section> : null}
    <Dialog open={open} title="Create suite" description="Only immutable, published Dataset versions are available." onClose={() => setOpen(false)}><SuiteForm value={form} onChange={setForm} versions={versions.data ?? []} submitLabel="Create" busy={create.isPending} onSubmit={(event) => { event.preventDefault(); create.mutate(); }} /><button className="secondary-action" onClick={() => setOpen(false)}>Cancel</button></Dialog>
  </main>;
}
