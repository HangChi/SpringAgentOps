import type { ReactNode } from "react";

export function PageState({ kind, title, body, action }: {
  kind: "loading" | "empty" | "error";
  title: string;
  body?: string;
  action?: ReactNode;
}) {
  return (
    <section className={`page-state page-state-${kind}`} role={kind === "error" ? "alert" : "status"}>
      <span className="state-signal" aria-hidden="true" />
      <h2>{title}</h2>
      {body ? <p>{body}</p> : null}
      {action ? <div className="page-state-action">{action}</div> : null}
    </section>
  );
}
