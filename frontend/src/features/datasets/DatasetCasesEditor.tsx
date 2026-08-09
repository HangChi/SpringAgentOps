import { useMemo } from "react";

import { useI18n } from "../../shared/i18n/I18nProvider";

export type JsonlFeedback = { line: number; message: string };

export function DatasetCasesEditor({ value, onChange, readOnly }: {
  value: string;
  onChange: (value: string) => void;
  readOnly?: boolean;
}) {
  const { t } = useI18n();
  const feedback = useMemo(() => validateJsonl(value), [value]);
  const lineCount = value === "" ? 0 : value.split(/\r?\n/).filter(Boolean).length;
  return <div className="cases-editor">
    <div className="editor-meta"><span>{t("dataset.editorCount", { count: lineCount })}</span><span>{t(readOnly ? "dataset.editorImmutable" : "dataset.editorHint")}</span></div>
    <label htmlFor="dataset-cases" className="sr-only">{t("dataset.editorLabel")}</label>
    <textarea id="dataset-cases" className="mono" spellCheck={false} rows={18} readOnly={readOnly} value={value} onChange={(event) => onChange(event.target.value)} />
    {!readOnly && feedback.length > 0 ? <ul className="editor-feedback" aria-label={t("dataset.feedbackLabel")}>{feedback.slice(0, 10).map((item) => <li key={`${item.line}:${item.message}`}><strong>{t("dataset.line", { line: item.line })}</strong> {item.message}</li>)}</ul> : null}
  </div>;
}

export function validateJsonl(value: string): JsonlFeedback[] {
  const errors: JsonlFeedback[] = [];
  const ids = new Set<string>();
  value.split(/\r?\n/).forEach((line, index) => {
    if (!line.trim()) return;
    try {
      const parsed = JSON.parse(line) as Record<string, unknown>;
      if (!parsed || Array.isArray(parsed) || typeof parsed !== "object") {
        errors.push({ line: index + 1, message: "must be a JSON object" });
        return;
      }
      if (typeof parsed.id !== "string" || !parsed.id.trim()) errors.push({ line: index + 1, message: "id is required" });
      else if (ids.has(parsed.id)) errors.push({ line: index + 1, message: `duplicate id ${parsed.id}` });
      else ids.add(parsed.id);
      if (typeof parsed.name !== "string" || !parsed.name.trim()) errors.push({ line: index + 1, message: "name is required" });
      if (!("input" in parsed)) errors.push({ line: index + 1, message: "input is required" });
    } catch {
      errors.push({ line: index + 1, message: "is not valid JSON" });
    }
  });
  return errors;
}
