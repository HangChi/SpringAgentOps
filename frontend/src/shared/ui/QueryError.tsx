export function QueryError({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  const status = typeof error === "object" && error && "status" in error ? Number(error.status) : 0;
  const copy = status === 429
    ? ["Query rate limit reached", "Wait a moment, then retry this trace query."]
    : status === 401 || status === 403 || status === 404
      ? ["Project access could not be verified", "Check your Project access, then return to the trace list."]
      : ["Trace query is unavailable", "Shorten the time range or reload the query."];
  return <section className="error-state" role="alert"><p className="eyebrow">Signal interrupted</p><h2>{copy[0]}</h2><p>{copy[1]}</p><button onClick={onRetry}>Retry trace query</button></section>;
}
