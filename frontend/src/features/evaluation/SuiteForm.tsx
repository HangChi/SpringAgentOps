import { type FormEvent, useMemo } from "react";

import { Field } from "../../shared/ui/Field";
import type { CreateSuite, PublishedDatasetVersion } from "./evaluation-api";

export type SuiteFormValue = {
  name: string; datasetVersionId: string; endpoint: string; secretRef: string;
  evaluatorsJson: string; concurrency: string; timeoutSeconds: string; maxAttempts: string;
  maxResponseBytes: string; maxRunTokens: string; maxRunCostMicros: string; failureBudget: string;
};

export const emptySuiteForm: SuiteFormValue = { name: "", datasetVersionId: "", endpoint: "", secretRef: "", evaluatorsJson: "[]", concurrency: "1", timeoutSeconds: "30", maxAttempts: "1", maxResponseBytes: "1048576", maxRunTokens: "0", maxRunCostMicros: "0", failureBudget: "0" };

export function suiteCommand(value: SuiteFormValue): CreateSuite {
  return {
    name: value.name.trim(), datasetVersionId: value.datasetVersionId,
    endpoint: value.endpoint.trim(), secretRef: value.secretRef.trim() || null,
    evaluatorRefs: [], evaluators: JSON.parse(value.evaluatorsJson),
    limits: { concurrency: Number(value.concurrency), timeoutSeconds: Number(value.timeoutSeconds), maxAttempts: Number(value.maxAttempts), maxResponseBytes: Number(value.maxResponseBytes), maxRunTokens: Number(value.maxRunTokens), maxRunCostMicros: Number(value.maxRunCostMicros), failureBudget: Number(value.failureBudget) },
  };
}

export function SuiteForm({ value, onChange, versions, onSubmit, submitLabel, busy }: { value: SuiteFormValue; onChange: (value: SuiteFormValue) => void; versions: PublishedDatasetVersion[]; onSubmit: (event: FormEvent) => void; submitLabel: string; busy?: boolean }) {
  const evaluatorError = useMemo(() => { try { const parsed = JSON.parse(value.evaluatorsJson); return Array.isArray(parsed) ? undefined : "Evaluator definitions must be an array."; } catch { return "Evaluator definitions must be valid JSON."; } }, [value.evaluatorsJson]);
  const field = (name: keyof SuiteFormValue) => (event: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) => onChange({ ...value, [name]: event.target.value });
  return <form className="entity-form suite-form" onSubmit={onSubmit}>
    <Field label="Name" htmlFor="suite-name"><input id="suite-name" required value={value.name} onChange={field("name")} /></Field>
    <Field label="Dataset version" htmlFor="suite-dataset"><select id="suite-dataset" required value={value.datasetVersionId} onChange={field("datasetVersionId")}><option value="">Select a published version</option>{versions.map((version) => <option key={version.id} value={version.id}>{version.label} · {version.caseCount} cases</option>)}</select></Field>
    <Field label="Agent endpoint" htmlFor="suite-endpoint"><input id="suite-endpoint" type="url" required placeholder="http://agent:8090/evaluate" value={value.endpoint} onChange={field("endpoint")} /></Field>
    <Field label="Secret reference" htmlFor="suite-secret" hint="Optional control-plane reference; the secret value is never returned."><input id="suite-secret" value={value.secretRef} onChange={field("secretRef")} /></Field>
    <Field label="Evaluator definitions" htmlFor="suite-evaluators" hint={'JSON array, for example [{"id":"exact","type":"EXACT_MATCH","version":"1.0.0","enabled":true,"config":{}}].'} error={evaluatorError}><textarea id="suite-evaluators" className="mono" rows={7} value={value.evaluatorsJson} onChange={field("evaluatorsJson")} /></Field>
    <fieldset className="limits-grid"><legend>Run limits</legend>{([['concurrency','Concurrency'],['timeoutSeconds','Timeout seconds'],['maxAttempts','Max attempts'],['maxResponseBytes','Max response bytes'],['maxRunTokens','Max run tokens'],['maxRunCostMicros','Max cost (micros)'],['failureBudget','Failure budget']] as const).map(([name, label]) => <label key={name}>{label}<input type="number" min={name === "maxRunTokens" || name === "maxRunCostMicros" || name === "failureBudget" ? 0 : 1} value={value[name]} onChange={field(name)} /></label>)}</fieldset>
    <button className="primary-action" disabled={busy || Boolean(evaluatorError)}>{busy ? "Saving…" : submitLabel}</button>
  </form>;
}
