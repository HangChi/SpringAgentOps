import { readdirSync, statSync } from "node:fs";
import { extname, join } from "node:path";
import { fileURLToPath } from "node:url";

const assetsDirectory = fileURLToPath(new URL("../dist/assets/", import.meta.url));
const budgets = new Map([
  [".js", 350 * 1024],
  [".css", 20 * 1024],
]);

for (const [extension, budget] of budgets) {
  const files = readdirSync(assetsDirectory).filter((file) => extname(file) === extension);
  const bytes = files.reduce((total, file) => total + statSync(join(assetsDirectory, file)).size, 0);
  if (bytes > budget) {
    throw new Error(`${extension} bundle is ${bytes} bytes; budget is ${budget} bytes.`);
  }
  console.log(`${extension} bundle: ${bytes} / ${budget} bytes`);
}
