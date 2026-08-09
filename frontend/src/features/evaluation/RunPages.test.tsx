import { runRefetchInterval } from "./RunDetailPage";

it("polls only active runs", () => {
  expect(runRefetchInterval({ state: { data: { status: "PENDING" } } })).toBe(5000);
  expect(runRefetchInterval({ state: { data: { status: "RUNNING" } } })).toBe(5000);
  expect(runRefetchInterval({ state: { data: { status: "COMPLETED" } } })).toBe(false);
  expect(runRefetchInterval({ state: { data: { status: "FAILED" } } })).toBe(false);
});
