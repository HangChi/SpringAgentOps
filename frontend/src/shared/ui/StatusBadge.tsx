import type { ReactNode } from "react";

export function StatusBadge({ tone, children }: {
  tone: "neutral" | "success" | "warning" | "danger" | "info";
  children: ReactNode;
}) {
  return <span className="status-badge" data-tone={tone}><span aria-hidden="true" />{children}</span>;
}
