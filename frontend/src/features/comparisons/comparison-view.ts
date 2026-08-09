export function classifyComparison(changes: { newFailures: string[]; fixed: string[] }) {
  if (changes.newFailures.length) return "Regressed";
  if (changes.fixed.length) return "Improved";
  return "Unchanged";
}

export function signedDelta(value: number | null | undefined, label: string) {
  if (value == null || !Number.isFinite(value)) return `Not comparable ${label}`;
  const sign = value > 0 ? "+" : "";
  return `${sign}${(value * 100).toFixed(1)}% ${label}`;
}
