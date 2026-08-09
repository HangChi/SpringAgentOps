import createClient from "openapi-fetch";

import type { components, operations, paths } from "../../shared/api/generated/dataset-schema";
import { ApiProblemError, readApiProblem } from "../../shared/api/problem";

export type Dataset = components["schemas"]["Dataset"];
export type DatasetVersion = components["schemas"]["Version"];
export type DatasetList = components["schemas"]["DatasetList"];
export type CreateDataset = components["schemas"]["CreateDataset"];
export type UpdateDataset = components["schemas"]["UpdateDataset"];
export type CopyDataset = components["schemas"]["CopyDataset"];

export type DatasetFilters = {
  query?: string;
  status?: "ACTIVE" | "ARCHIVED" | "ALL";
  limit?: number;
  cursor?: string;
};

export const datasetKeys = {
  all: (projectSlug: string) => ["projects", projectSlug, "datasets"] as const,
  list: (projectSlug: string, filters: DatasetFilters) =>
    ["projects", projectSlug, "datasets", "list", filters] as const,
  detail: (projectSlug: string, datasetId: string) =>
    ["projects", projectSlug, "datasets", "detail", datasetId] as const,
  versions: (projectSlug: string, datasetId: string) =>
    ["projects", projectSlug, "datasets", "versions", datasetId] as const,
  export: (projectSlug: string, datasetId: string, version: number) =>
    ["projects", projectSlug, "datasets", "export", datasetId, version] as const,
};

export interface DatasetApi {
  list(projectSlug: string, filters: DatasetFilters, signal: AbortSignal): Promise<DatasetList>;
  create(projectSlug: string, command: CreateDataset): Promise<Dataset>;
  get(projectSlug: string, datasetId: string, signal: AbortSignal): Promise<Dataset>;
  update(projectSlug: string, datasetId: string, command: UpdateDataset): Promise<Dataset>;
  archive(projectSlug: string, datasetId: string): Promise<Dataset>;
  copy(projectSlug: string, datasetId: string, command: CopyDataset): Promise<Dataset>;
  versions(projectSlug: string, datasetId: string, signal: AbortSignal): Promise<DatasetVersion[]>;
  importVersion(projectSlug: string, datasetId: string, jsonl: string): Promise<DatasetVersion>;
  replaceDraft(projectSlug: string, datasetId: string, version: number, jsonl: string): Promise<DatasetVersion>;
  publish(projectSlug: string, datasetId: string, version: number): Promise<DatasetVersion>;
  exportVersion(projectSlug: string, datasetId: string, version: number, signal: AbortSignal): Promise<string>;
}

export function createDatasetApi(baseUrl = typeof window === "undefined" ? "" : window.location.origin): DatasetApi {
  const client = createClient<paths>({ baseUrl });
  const url = (path: string) => `${baseUrl}${path}`;
  return {
    async list(projectSlug, filters, signal) {
      const query: NonNullable<operations["listDatasets"]["parameters"]["query"]> = {
        query: filters.query || undefined,
        status: filters.status === "ALL" ? undefined : filters.status,
        includeArchived: filters.status === "ALL" || undefined,
        limit: filters.limit ?? 50,
        cursor: filters.cursor,
      };
      return unwrap(await client.GET("/api/v1/projects/{projectId}/datasets", {
        params: { path: { projectId: projectSlug }, query }, signal,
      }));
    },
    async create(projectSlug, command) {
      return unwrap(await client.POST("/api/v1/projects/{projectId}/datasets", {
        params: { path: { projectId: projectSlug } }, body: command,
      }));
    },
    async get(projectSlug, datasetId, signal) {
      return unwrap(await client.GET("/api/v1/projects/{projectId}/datasets/{datasetId}", {
        params: { path: { projectId: projectSlug, datasetId } }, signal,
      }));
    },
    async update(projectSlug, datasetId, command) {
      return unwrap(await client.PATCH("/api/v1/projects/{projectId}/datasets/{datasetId}", {
        params: { path: { projectId: projectSlug, datasetId } }, body: command,
      }));
    },
    async archive(projectSlug, datasetId) {
      return unwrap(await client.POST("/api/v1/projects/{projectId}/datasets/{datasetId}/archive", {
        params: { path: { projectId: projectSlug, datasetId } },
      }));
    },
    async copy(projectSlug, datasetId, command) {
      return unwrap(await client.POST("/api/v1/projects/{projectId}/datasets/{datasetId}/copy", {
        params: { path: { projectId: projectSlug, datasetId } }, body: command,
      }));
    },
    async versions(projectSlug, datasetId, signal) {
      const result = await client.GET("/api/v1/projects/{projectId}/datasets/{datasetId}/versions", {
        params: { path: { projectId: projectSlug, datasetId } }, signal,
      });
      return unwrap(result).items;
    },
    async importVersion(projectSlug, datasetId, jsonl) {
      return sendJsonl(url(`/api/v1/projects/${encodeURIComponent(projectSlug)}/datasets/${datasetId}/versions/import`), jsonl, {
        "Idempotency-Key": randomId(),
      });
    },
    async replaceDraft(projectSlug, datasetId, version, jsonl) {
      return sendJsonl(url(`/api/v1/projects/${encodeURIComponent(projectSlug)}/datasets/${datasetId}/versions/${version}/cases`), jsonl, {}, "PUT");
    },
    async publish(projectSlug, datasetId, version) {
      const response = await fetch(url(`/api/v1/projects/${encodeURIComponent(projectSlug)}/datasets/${datasetId}/versions/${version}/publish`), { method: "POST" });
      return jsonResponse<DatasetVersion>(response);
    },
    async exportVersion(projectSlug, datasetId, version, signal) {
      const response = await fetch(url(`/api/v1/projects/${encodeURIComponent(projectSlug)}/datasets/${datasetId}/versions/${version}/export`), { signal });
      if (!response.ok) throw new ApiProblemError(await readApiProblem(response));
      return response.text();
    },
  };
}

async function sendJsonl(url: string, jsonl: string, headers: Record<string, string>, method = "POST") {
  const response = await fetch(url, {
    method,
    headers: { ...headers, "Content-Type": "application/x-ndjson;version=1" },
    body: jsonl.endsWith("\n") ? jsonl : `${jsonl}\n`,
  });
  return jsonResponse<DatasetVersion>(response);
}

async function jsonResponse<T>(response: Response): Promise<T> {
  if (!response.ok) throw new ApiProblemError(await readApiProblem(response));
  return response.json() as Promise<T>;
}

function unwrap<T extends { data?: unknown; error?: unknown; response: Response }>(result: T) {
  if (result.data !== undefined) return result.data as NonNullable<T["data"]>;
  const error = result.error as components["schemas"]["Problem"] | undefined;
  throw new ApiProblemError({
    status: result.response.status,
    code: error?.code ?? "REQUEST_FAILED",
    message: error?.message ?? "Dataset request failed",
    fields: error?.errors?.map((field) => ({ path: `line ${field.line}${field.path}`, message: field.message })) ?? [],
  });
}

function randomId() {
  return globalThis.crypto?.randomUUID?.() ?? `dataset-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}
