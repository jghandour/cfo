// node tools/citations/download.mjs [outDir] [law ...]
// Fetches each act and regulation citations.json cites and writes its text to outDir (default src/test/resources/law)
// as <law>-<version date>.txt: the whole text for the acts marked "whole", else the sections the cited provisions are
// in and the act's "sections" (read by the reference models only). A stored file of the same law with another version
// date is removed. Names after outDir limit it to those laws.
import { existsSync, mkdirSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { LAW_DIR, fetchAct, fileName, keep, loadCitations, parse, render } from "./law.mjs";

const [out = LAW_DIR, ...only] = process.argv.slice(2);
const today = new Date().toISOString().slice(0, 10);
mkdirSync(out, { recursive: true });

let failed = 0;
for (const [name, act] of Object.entries(loadCitations().acts)) {
  if (only.length && !only.includes(act.law)) continue;
  try {
    const { raw, storedAsXml: isXml } = await fetchAct(act);
    const parsed = parse(act, raw);
    const kept = isXml ? null : keep(act, parsed.blocks);
    if (kept?.missing.length) throw new Error(`sections not found in the source: ${kept.missing.join(", ")}`);
    const file = fileName(act, parsed.date, isXml ? "xml" : "txt");
    for (const old of readdirSync(out)) {
      if (old !== file && old.startsWith(`${act.law}-`)
        && /^\d{4}-\d{2}-\d{2}\.(?:txt|xml)$/.test(old.slice(act.law.length + 1))) {
        rmSync(`${out}/${old}`);
      }
    }
    const text = isXml ? raw : render(name, act, parsed, kept, today);
    writeFileSync(`${out}/${file}`, text);
    console.log(`ok   ${file}  ${isXml ? "raw xml" : `${kept.blocks.length} blocks`}, ${text.length} bytes`);
  } catch (error) {
    failed++;
    console.log(`FAIL ${name} (${act.url}): ${error.message}`);
  }
}
if (existsSync(out)) process.exit(failed ? 1 : 0);
