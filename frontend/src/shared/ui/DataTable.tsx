import type { ReactNode } from "react";

export function DataTable({ label, children }: { label: string; children: ReactNode }) {
  return <div className="data-table-scroll"><table aria-label={label}>{children}</table></div>;
}
