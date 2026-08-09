import { readdirSync, statSync } from "node:fs";
import { extname, join } from "node:path";
import { fileURLToPath } from "node:url";

const assetsDirectory = fileURLToPath(new URL("../dist/assets/", import.meta.url));
const javascript = readdirSync(assetsDirectory).filter((file) => extname(file) === ".js");
const entry = javascript.find((file) => file.startsWith("index-"));
if (!entry) throw new Error("Vite entry chunk was not found.");
const initialEntryBytes = statSync(join(assetsDirectory, entry)).size;
if (initialEntryBytes > 360 * 1024) throw new Error(`initial entry is ${initialEntryBytes} bytes`);
for (const file of javascript.filter((value) => value !== entry)) {
  const bytes = statSync(join(assetsDirectory, file)).size;
  if (bytes > 140 * 1024) throw new Error(`lazy feature ${file} is ${bytes} bytes`);
}
const cssBytes = readdirSync(assetsDirectory).filter((file) => extname(file) === ".css")
  .reduce((total, file) => total + statSync(join(assetsDirectory, file)).size, 0);
if (cssBytes > 45 * 1024) throw new Error(`CSS bundle is ${cssBytes} bytes`);
console.log(`initial entry: ${initialEntryBytes} / ${360 * 1024} bytes`);
console.log(`lazy chunks: ${javascript.length - 1}, each <= ${140 * 1024} bytes`);
console.log(`CSS: ${cssBytes} / ${45 * 1024} bytes`);
