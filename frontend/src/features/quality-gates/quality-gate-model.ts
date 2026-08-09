import type { components } from "../../shared/api/generated/quality-gate-schema";
export type Rule = components["schemas"]["Rule"];
export type RuleType = components["schemas"]["RuleType"];
export const ruleTypes: RuleType[] = ["SUCCESS_RATE_MAX_DROP_PERCENT","AVERAGE_SCORE_MINIMUM","AVERAGE_COST_MAX_INCREASE_PERCENT","P95_LATENCY_MAX_INCREASE_PERCENT","SECURITY_EVALUATOR_ZERO_FAILURES","CORE_CASES_MUST_PASS"];
export function makeRule(type: RuleType, index: number): Rule {
  const base: Rule = { id: `rule-${index + 1}`, type, missingPolicy: "NOT_EVALUATED", threshold: null, minCoverage: null, caseIds: null, evaluatorSelector: null };
  if (type === "CORE_CASES_MUST_PASS") return { ...base, caseIds: ["case-id"] };
  if (type === "SECURITY_EVALUATOR_ZERO_FAILURES") return { ...base, evaluatorSelector: { tag: "security" } };
  return { ...base, threshold: 0 };
}
