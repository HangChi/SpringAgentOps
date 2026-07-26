import { useQuery } from "@tanstack/react-query";
import { useState } from "react";

import type { ContentSlot, TraceApi } from "../../shared/api/trace-api";
import { type MessageKey, useI18n } from "../../shared/i18n/I18nProvider";

const LABELS: Record<ContentSlot, MessageKey> = {
  input: "content.input",
  output: "content.output",
  stackTrace: "content.stackTrace",
};

export function ContentSlotPanel({ api, projectId, traceId, spanId, slot, availability }: { api: TraceApi; projectId: string; traceId: string; spanId: string; slot: ContentSlot; availability: string }) {
  const { locale, t } = useI18n();
  const [expanded, setExpanded] = useState(false);
  const [copyWarning, setCopyWarning] = useState(false);
  const query = useQuery({
    queryKey: ["content", projectId, traceId, spanId, slot],
    queryFn: ({ signal }) => api.getSpanContent(projectId, traceId, spanId, slot, signal),
    enabled: expanded && availability === "AVAILABLE",
    gcTime: 0,
    staleTime: 0,
  });
  const state = query.data?.state ?? availability;
  const value = query.data?.value;
  const label = t(LABELS[slot]);
  const actionLabel = locale === "en" ? label.toLocaleLowerCase("en") : label;

  return <div className="content-slot">
    <div className="content-slot-head"><strong>{label}</strong><span>{humanState(state, t)}</span></div>
    {availability === "AVAILABLE" && !expanded ? <button type="button" onClick={() => setExpanded(true)}>{t("content.load", { name: actionLabel })}</button> : null}
    {expanded && availability === "AVAILABLE" && query.isPending ? <p role="status">{t("content.loading", { name: actionLabel })}</p> : null}
    {expanded && query.isError ? <div role="alert"><p>{t("content.loadError")}</p><button type="button" onClick={() => query.refetch()}>{t("content.retry")}</button></div> : null}
    {expanded && query.isSuccess && state === "AVAILABLE" ? <div className="content-value"><pre>{textValue(value)}</pre><button type="button" onClick={() => setCopyWarning(true)}>{t("content.copy")}</button></div> : null}
    {copyWarning ? <div className="copy-warning" role="alert"><p>{t("content.copyWarning")}</p><button type="button" onClick={async () => { await navigator.clipboard.writeText(textValue(value)); setCopyWarning(false); }}>{t("content.copyAnyway")}</button><button type="button" onClick={() => setCopyWarning(false)}>{t("content.cancel")}</button></div> : null}
  </div>;
}

function humanState(state: string, t: ReturnType<typeof useI18n>["t"]) {
  switch (state) {
    case "NOT_CAPTURED": return t("content.notCaptured");
    case "CAPTURED_EMPTY": return t("content.capturedEmpty");
    case "EXPIRED": return t("content.expired");
    case "DELETED": return t("content.deleted");
    case "AVAILABLE": return t("content.available");
    default: return state;
  }
}

function textValue(value: unknown) {
  return typeof value === "string" ? value : JSON.stringify(value, null, 2);
}
