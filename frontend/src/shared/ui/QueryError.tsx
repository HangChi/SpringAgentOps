import { type MessageKey, useI18n } from "../i18n/I18nProvider";

export function QueryError({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  const { t } = useI18n();
  const status = typeof error === "object" && error && "status" in error ? Number(error.status) : 0;
  const copy: [MessageKey, MessageKey] = status === 429
    ? ["error.rateTitle", "error.rateBody"]
    : status === 401 || status === 403 || status === 404
      ? ["error.accessTitle", "error.accessBody"]
      : ["error.unavailableTitle", "error.unavailableBody"];
  return <section className="error-state" role="alert"><p className="eyebrow">{t("error.signal")}</p><h2>{t(copy[0])}</h2><p>{t(copy[1])}</p><button type="button" onClick={onRetry}>{t("error.retry")}</button></section>;
}
