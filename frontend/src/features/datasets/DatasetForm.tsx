import type { FormEvent } from "react";

import { useI18n } from "../../shared/i18n/I18nProvider";
import { Field } from "../../shared/ui/Field";

export type DatasetFormValue = { name: string; description: string };

export function DatasetForm({ value, onChange, onSubmit, submitLabel, busy, error }: {
  value: DatasetFormValue;
  onChange: (value: DatasetFormValue) => void;
  onSubmit: (event: FormEvent<HTMLFormElement>) => void;
  submitLabel: string;
  busy?: boolean;
  error?: string;
}) {
  const { t } = useI18n();
  return <form className="entity-form" onSubmit={onSubmit}>
    <Field label={t("dataset.name")} htmlFor="dataset-name" error={error}>
      <input id="dataset-name" required maxLength={256} value={value.name} onChange={(event) => onChange({ ...value, name: event.target.value })} />
    </Field>
    <Field label={t("dataset.description")} htmlFor="dataset-description" hint={t("dataset.descriptionHint")}>
      <textarea id="dataset-description" rows={4} maxLength={4000} value={value.description} onChange={(event) => onChange({ ...value, description: event.target.value })} />
    </Field>
    <button className="primary-action" disabled={busy} type="submit">{busy ? t("dataset.saving") : submitLabel}</button>
  </form>;
}
