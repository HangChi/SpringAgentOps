import createClient from "openapi-fetch";

import type { components, paths } from "../../shared/api/generated/overview-schema";
import { ApiProblemError, readApiProblem } from "../../shared/api/problem";

export type ProjectOverview = components["schemas"]["ProjectOverview"];

export interface OverviewApi {
  getProjectOverview(projectSlug: string, window: string, signal: AbortSignal): Promise<ProjectOverview>;
}

export function createOverviewApi(baseUrl = typeof window === "undefined" ? "" : window.location.origin): OverviewApi {
  const client = createClient<paths>({ baseUrl });
  return {
    async getProjectOverview(projectSlug, window, signal) {
      const result = await client.GET("/api/v1/projects/{projectSlug}/overview", {
        params: { path: { projectSlug }, query: { window } },
        signal,
      });
      if (result.data) return result.data;
      throw new ApiProblemError(await readApiProblem(result.response));
    },
  };
}
