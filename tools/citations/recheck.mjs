// node tools/citations/recheck.mjs [dir]
// The yearly re-check: downloads the current text of every act and regulation citations.json cites into a temporary
// directory (dir if given), compares it with the stored text in src/test/resources/law, and lists each cited provision
// whose section's words changed, with the lines that changed and the code and reference files that cite it. A provision
// whose recorded words are no longer in the new text is marked WORDS GONE; one whose section changed elsewhere,
// CHANGED (read the lines). Exits 1 if any cited section changed, was removed or can't be fetched.
import { mkdirSync, mkdtempSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { LAW_DIR, federalXmlBlocks, fetchAct, fileName, keep, loadCitations, normalize, parse, render, sectionOf } from "./law.mjs";

const dir = process.argv[2] ?? mkdtempSync(join(tmpdir(), "citations-"));
mkdirSync(dir, { recursive: true });
const today = new Date().toISOString().slice(0, 10);
const citations = loadCitations();

// The blocks of a stored file, by the section they hold ("" for what leads the first one; "Schedule 3, 7" for a
// schedule's section).
const SECTION = /^(\d+(?:\.\d+)*)\.?\s/;
function blocksOf(text, isXml = false) {
  if (isXml) {
    const byLabel = new Map();
    for (const block of federalXmlBlocks(text)) {
      byLabel.set(block.label, block.lines);
    }
    return byLabel;
  }
  const body = text.slice(text.indexOf("\n----------------------------------------------------------------------\n") + 72);
  const byLabel = new Map();
  for (const block of body.split(/\n\n+/).map(b => b.trim()).filter(Boolean)) {
    const lines = block.split("\n");
    const schedule = /^Schedule [\d.]+$/.test(lines[0]) ? lines[0] : "";
    const line = lines.find(l => SECTION.test(l));
    const number = line ? SECTION.exec(line)[1] : "";
    byLabel.set(schedule && number ? `${schedule}, ${number}` : number, lines);
  }
  return byLabel;
}

// As CitationsTest: the quote's pieces, between its ellipses, are in the text in order.
function quotes(text, quote) {
  let from = 0;
  for (const piece of normalize(quote).split(/\s*(?:\.\.\.|…)\s*/)) {
    if (!piece) continue;
    const at = text.indexOf(piece, from);
    if (at < 0) return false;
    from = at + piece.length;
  }
  return true;
}

// Where the code cites "ACT section": @Statute annotations in src/main/java.
function* javaFiles(path) {
  for (const entry of readdirSync(path, { withFileTypes: true })) {
    const full = join(path, entry.name);
    if (entry.isDirectory()) yield* javaFiles(full);
    else if (entry.name.endsWith(".java")) yield full;
  }
}
const citedBy = new Map();
for (const file of javaFiles("src/main/java")) {
  const text = readFileSync(file, "utf8");
  for (const m of text.matchAll(/act\s*=\s*(?:Act\.)?(\w+)\s*,\s*section\s*=\s*"([^"]*)"/g)) {
    const [, act, section] = m;
    const line = text.slice(0, m.index).split("\n").length;
    const key = `${act} ${section}`;
    if (!citedBy.has(key)) citedBy.set(key, new Set());
    citedBy.get(key).add(`${file}:${line}`);
  }
}
const referencedBy = new Map();
for (const [path, sources] of Object.entries(citations.references)) {
  for (const keys of Object.values(sources)) {
    for (const key of keys) {
      if (!referencedBy.has(key)) referencedBy.set(key, new Set());
      referencedBy.get(key).add(`src/main/resources/reference/${path}`);
    }
  }
}

let problems = 0;
console.log(`Downloading the current texts into ${dir}`);
for (const [name, act] of Object.entries(citations.acts)) {
  const stored = readdirSync(LAW_DIR).filter(f => f.startsWith(`${act.law}-`)
    && /^\d{4}-\d{2}-\d{2}\.(?:txt|xml)$/.test(f.slice(act.law.length + 1)));
  if (stored.length !== 1) {
    console.log(`${name}: ${stored.length} stored files for law ${act.law}`);
    problems++;
    continue;
  }
  let fresh;
  try {
    const { raw, storedAsXml: isXml } = await fetchAct(act);
    const parsed = parse(act, raw);
    const kept = isXml ? { blocks: parsed.blocks, missing: [] } : keep(act, parsed.blocks);
    const text = isXml ? raw : render(name, act, parsed, kept, today);
    const file = fileName(act, parsed.date, isXml ? "xml" : "txt");
    writeFileSync(join(dir, file), text);
    fresh = { file, text, isXml, missing: kept.missing };
  } catch (error) {
    console.log(`${name}: can't be fetched: ${error.message}`);
    problems++;
    continue;
  }
  const oldBlocks = blocksOf(readFileSync(join(LAW_DIR, stored[0]), "utf8"), stored[0].endsWith(".xml"));
  const newBlocks = blocksOf(fresh.text, fresh.isXml);
  const newText = normalize(fresh.isXml ? [...newBlocks.values()].flat().join(" ") : fresh.text.slice(fresh.text.indexOf("\n----------")));
  const cited = new Map();
  for (const [key, provision] of Object.entries(act.provisions)) {
    const section = sectionOf(key) ?? "(whole text)";
    if (!cited.has(section)) cited.set(section, []);
    cited.get(section).push([key, provision]);
  }
  const changed = [];
  for (const [section, provisions] of cited) {
    const whole = section === "(whole text)";
    const before = whole ? [...oldBlocks.values()].flat() : oldBlocks.get(section);
    const after = whole ? [...newBlocks.values()].flat() : newBlocks.get(section);
    const same = before && after && normalize(before.join(" ")) === normalize(after.join(" "));
    if (same) continue;
    problems++;
    const removed = before ? before.filter(l => !(after ?? []).includes(l)) : [];
    const added = after ? after.filter(l => !(before ?? []).includes(l)) : [];
    const lines = [`  section ${section}: ${after ? "words changed" : "NOT IN THE NEW TEXT"}`];
    for (const [key, provision] of provisions) {
      const gone = ["quote", "words"].some(f => provision[f] && !quotes(newText, provision[f]));
      const by = [...(citedBy.get(`${name} ${key}`) ?? []), ...(referencedBy.get(`${name} ${key}`) ?? [])];
      lines.push(`    ${gone ? "WORDS GONE" : "CHANGED   "} ${name} ${key}  cited by ${by.length ? by.join(", ") : "(citations.json only)"}`);
    }
    for (const l of removed) lines.push(`    - ${l.slice(0, 240)}`);
    for (const l of added) lines.push(`    + ${l.slice(0, 240)}`);
    changed.push(...lines);
  }
  const versions = `${stored[0]} -> ${fresh.file}`;
  const wholeChanged = oldBlocks.size !== newBlocks.size || [...oldBlocks].some(([k, v]) => !newBlocks.has(k) || normalize(newBlocks.get(k).join(" ")) !== normalize(v.join(" ")));
  console.log(`${name}: ${versions}${changed.length ? "" : wholeChanged ? " (text changed only where nothing is cited)" : " (same words)"}`);
  for (const line of changed) console.log(line);
  for (const section of fresh.missing) console.log(`  section ${section}: NOT IN THE NEW TEXT`);
  problems += fresh.missing.length;
}
console.log(problems ? `${problems} cited section(s) changed, missing or not fetched.` : "Every cited section's words are the same as the stored text's.");
process.exit(problems ? 1 : 0);
