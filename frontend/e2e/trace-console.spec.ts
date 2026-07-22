import { expect, test } from "@playwright/test";

import { traceDetail, tracePage } from "../src/test/fixtures";

test.beforeEach(async ({ page }) => {
  await page.route("**/api/v1/projects/project-alpha/traces**", async (route) => {
    const url = new URL(route.request().url());
    if (url.pathname.includes("/contents/")) {
      await route.fulfill({
        status: 200,
        headers: { "cache-control": "no-store, private" },
        contentType: "application/json",
        body: JSON.stringify({ state: "AVAILABLE", mediaType: "text/plain", value: "safe output" }),
      });
      return;
    }
    if (url.pathname.endsWith(`/${traceDetail.trace.traceId}`)) {
      await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(traceDetail) });
      return;
    }
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(tracePage()) });
  });
});

test("filters, traces, and lazy content form one privacy-safe investigation flow", async ({ page }, testInfo) => {
  let contentRequests = 0;
  page.on("request", (request) => {
    if (request.url().includes("/contents/")) contentRequests += 1;
  });

  await page.goto("/projects/project-alpha/traces?status=ERROR");
  await expect(page.getByRole("heading", { name: "Trace signals" })).toBeVisible();
  await expect(page.getByLabel("Status")).toHaveValue("ERROR");
  await expect(page.getByRole("link", { name: /checkout-service/ })).toBeVisible();
  await expect(page).toHaveScreenshot("trace-list.png", { fullPage: true, animations: "disabled", maxDiffPixelRatio: 0.01 });

  await page.getByRole("link", { name: /checkout-service/ }).click();
  await expect(page.getByRole("heading", { name: "checkout-service" })).toBeVisible();
  expect(contentRequests).toBe(0);

  const root = page.getByRole("treeitem", { name: /Checkout agent/ });
  const inspector = page.getByRole("complementary", { name: "Span inspector" });
  if (testInfo.project.name === "mobile") {
    await expect(inspector).toBeHidden();
    await root.click();
  }
  await expect(inspector).toBeVisible();
  await page.getByRole("button", { name: "Load output" }).click();
  await expect(page.getByText("safe output")).toBeVisible();
  expect(contentRequests).toBe(1);

  if (testInfo.project.name === "mobile") {
    await page.getByRole("button", { name: "Close span inspector" }).click();
    await page.getByRole("treeitem", { name: /Generate answer/ }).click();
  } else {
    await page.getByRole("button", { name: /Select waterfall span Generate answer/ }).click();
  }
  await expect(page.getByRole("heading", { name: "Generate answer" })).toBeVisible();
  await expect(page).toHaveURL(/#span=b7ad6b7169203331$/);
  expect(await page.getByRole("link", { name: "Skip to trace data" }).evaluate((element) => element.getBoundingClientRect().bottom)).toBeLessThanOrEqual(0);
  await expect(page.getByText("Captured, content is empty")).toBeVisible();
  await expect(page.getByText(/Loading output/)).toHaveCount(0);
  await page.evaluate(() => window.scrollTo(0, 0));
  await expect(page).toHaveScreenshot("trace-detail.png", { animations: "disabled", maxDiffPixelRatio: 0.01 });

  if (testInfo.project.name === "mobile") {
    await page.getByRole("button", { name: "Close span inspector" }).click();
    await expect(inspector).toBeHidden();
    await expect(page.getByRole("treeitem", { name: /Generate answer/ })).toBeFocused();
  }
  expect(await page.evaluate(() => ({ local: localStorage.length, session: sessionStorage.length }))).toEqual({ local: 0, session: 0 });
});

test("reduced motion disables nonessential transitions", async ({ page }) => {
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/projects/project-alpha/traces");
  await expect(page.getByRole("heading", { name: "Trace signals" })).toBeVisible();
  await page.getByRole("link", { name: /checkout-service/ }).click();
  const duration = await page.locator(".span-row").first().evaluate((element) => getComputedStyle(element).transitionDuration);
  expect(Number.parseFloat(duration)).toBeLessThanOrEqual(0.01);
});
