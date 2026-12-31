// node tools/citations/read.mjs <law> [section ...]
// Prints plain-text sections from a stored law file in src/test/resources/law (.xml or .txt) without XML noise.
import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { LAW_DIR, federalXmlBlocks } from "./law.mjs";

const [law, ...sections] = process.argv.slice(2);
if (!law) {
  console.error("usage: node tools/citations/read.mjs <law> [section ...]");
  process.exit(2);
}
const matches = readdirSync(LAW_DIR).filter(
  f => f.startsWith(`${law}-`) && /^\d{4}-\d{2}-\d{2}\.(?:txt|xml)$/.test(f.slice(law.length + 1)),
);
if (matches.length !== 1) {
  console.error(`expected 1 stored file for ${law}, found ${matches.length}`);
  process.exit(1);
}
const file = matches[0];
const raw = readFileSync(join(LAW_DIR, file), "utf8");
if (!file.endsWith(".xml")) {
  console.log(raw);
  process.exit(0);
}
const wanted = new Set(sections);
const blocks = federalXmlBlocks(raw).filter(b => !wanted.size || wanted.has(b.label));
for (const b of blocks) {
  console.log(b.lines.join("\n"));
  console.log();
}
