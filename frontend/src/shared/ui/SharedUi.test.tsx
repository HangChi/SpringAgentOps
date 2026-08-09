import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { DataTable } from "./DataTable";
import { Field } from "./Field";
import { PageState } from "./PageState";
import { StatusBadge } from "./StatusBadge";

describe("shared console UI", () => {
  it("associates field errors and descriptions with the control", () => {
    render(
      <Field label="Project name" htmlFor="project-name" hint="Visible in navigation" error="Required">
        <input id="project-name" />
      </Field>,
    );
    const input = screen.getByLabelText("Project name");
    expect(input).toHaveAccessibleDescription("Visible in navigation Required");
    expect(input).toHaveAttribute("aria-invalid", "true");
  });

  it("provides named table, status, and actionable error state semantics", () => {
    render(
      <>
        <DataTable label="Evaluation runs">
          <thead><tr><th>Run</th></tr></thead>
          <tbody><tr><td>run-1</td></tr></tbody>
        </DataTable>
        <StatusBadge tone="success">Succeeded</StatusBadge>
        <PageState kind="error" title="Runs unavailable" body="Retry the query." action={<button>Retry</button>} />
      </>,
    );

    expect(screen.getByRole("table", { name: "Evaluation runs" })).toBeVisible();
    expect(screen.getByText("Succeeded")).toHaveAttribute("data-tone", "success");
    expect(screen.getByRole("alert")).toHaveTextContent("Runs unavailable");
    expect(screen.getByRole("button", { name: "Retry" })).toBeVisible();
  });
});
