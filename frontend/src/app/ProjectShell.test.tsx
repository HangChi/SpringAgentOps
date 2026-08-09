import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";

import { I18nProvider } from "../shared/i18n/I18nProvider";
import { ProjectShell } from "./ProjectShell";

describe("ProjectShell", () => {
  beforeEach(() => window.localStorage.setItem("springagentops.locale", "en"));

  it("keeps project navigation in the public slug and marks the active signal", () => {
    renderShell("/projects/project-alpha/datasets");

    expect(screen.getByRole("navigation", { name: "Project navigation" })).toBeVisible();
    expect(screen.getByRole("link", { name: "Datasets" })).toHaveAttribute(
      "href",
      "/projects/project-alpha/datasets",
    );
    expect(screen.getByRole("link", { name: "Datasets" })).toHaveAttribute(
      "aria-current",
      "page",
    );
    expect(screen.getByRole("link", { name: "Traces" })).toHaveAttribute(
      "href",
      "/projects/project-alpha/traces",
    );
    expect(screen.getByText("project-alpha")).toBeVisible();
  });

  it("renders the route content under one main landmark", () => {
    renderShell("/projects/project-alpha/traces");

    expect(screen.getByRole("main", { name: "Route content" })).toBeVisible();
    expect(screen.getByRole("link", { name: "Traces" })).toHaveAttribute(
      "aria-current",
      "page",
    );
  });
});

function renderShell(path: string) {
  render(
    <I18nProvider>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/projects/:projectId" element={<ProjectShell />}>
            <Route path="*" element={<main aria-label="Route content" />} />
          </Route>
        </Routes>
      </MemoryRouter>
    </I18nProvider>,
  );
}
