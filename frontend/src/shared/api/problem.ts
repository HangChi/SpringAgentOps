export type ApiProblem = {
  status: number;
  code: string;
  message: string;
  requestId?: string;
  fields: Array<{ path: string; message: string }>;
};

export class ApiProblemError extends Error {
  readonly problem: ApiProblem;

  constructor(problem: ApiProblem) {
    super(problem.message);
    this.name = "ApiProblemError";
    this.problem = problem;
  }
}

export async function readApiProblem(response: Response): Promise<ApiProblem> {
  let body: unknown;
  try {
    body = await response.json();
  } catch {
    body = null;
  }
  if (!isObject(body)) return fallback(response.status);
  const violations = Array.isArray(body.fields)
    ? body.fields
    : Array.isArray(body.errors) ? body.errors : [];
  return {
    status: response.status,
    code: text(body.code) ?? `HTTP_${response.status}`,
    message: text(body.message) ?? "The request could not be completed.",
    ...(text(body.requestId) ? { requestId: text(body.requestId) } : {}),
    fields: violations.flatMap((value) => {
      if (!isObject(value)) return [];
      const path = text(value.path);
      const message = text(value.message);
      return path && message ? [{ path, message }] : [];
    }),
  };
}

function fallback(status: number): ApiProblem {
  return { status, code: `HTTP_${status}`, message: "The request could not be completed.", fields: [] };
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function text(value: unknown): string | undefined {
  return typeof value === "string" && value.length > 0 ? value : undefined;
}
