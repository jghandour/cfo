// The law's text for the citations: fetched from Justice Laws and Ontario's e-Laws, cut into one block per provision
// (its number and marginal note kept), and written as the plain text CitationsTest reads (docs/testing.md). Shared by
// download.mjs and recheck.mjs.
import { readFileSync } from "node:fs";

export const CITATIONS = "src/test/resources/citations.json";
export const LAW_DIR = "src/test/resources/law";

export const loadCitations = () => JSON.parse(readFileSync(CITATIONS, "utf8"));

const entities = { amp: "&", lt: "<", gt: ">", quot: "\"", apos: "'", nbsp: " ", rsquo: "’", lsquo: "‘", ldquo: "“",
  rdquo: "”", mdash: "—", ndash: "–", times: "×", divide: "÷", hellip: "…", frac12: "½", frac14: "¼", frac34: "¾" };

const decode = text => text
  .replace(/&#(\d+);/g, (_, d) => String.fromCodePoint(+d))
  .replace(/&#x([0-9a-f]+);/gi, (_, h) => String.fromCodePoint(parseInt(h, 16)))
  .replace(/&(\w+);/g, (m, n) => entities[n] ?? m);

// Whitespace collapsed, and no space before closing punctuation or after an opening parenthesis (a tag's edge leaves
// one there); CitationsTest normalizes a quote the same way.
export const normalize = text => text
  .replace(/\p{Cf}/gu, "")
  .replace(/\s+/g, " ")
  .replace(/ ([,.;:)])/g, "$1")
  .replace(/\( /g, "(")
  .trim();

const ROW = "\u0001";
const BREAKING = /<\/?(?:p|li|ul|ol|dl|dt|dd|div|section|h[1-6]|table|tr|caption|br|blockquote|header|footer)\b[^>]*>/gi;

// A line per block element; a table row's cells are joined with " | ".
const linesOf = html => html
  .replace(/<(script|style)\b[\s\S]*?<\/\1>/gi, " ")
  .replace(/<\/t[dh]>/gi, " | ")
  .replace(BREAKING, ROW)
  .replace(/<[^>]+>/g, " ")
  .split(ROW)
  .map(line => normalize(decode(line)).replace(/ \|$/, ""))
  .filter(line => line.length > 0);

// ---------------------------------------------------------------------------------------------------------------
// Justice Laws (FullText.html)

const LABEL = /<a class="sectionLabel" id="s-([^"]+)">/;

/** The blocks of a Justice Laws page: [{ label, lines }], the lines before the first section under label "". */
export function federalBlocks(html) {
  const start = html.indexOf("<div class='docContents'");
  const end = html.indexOf('<h2 class="wb-inv">Page Details</h2>');
  const body = html.slice(start < 0 ? 0 : start, end < 0 ? html.length : end)
    .replace(/<dt id="\d+"><span class="DefinedTerm">[\s\S]*?<\/dt>/g, " ")
    .replace(/<div class="PITLink">[\s\S]*?<\/div>/g, " ")
    .replace(/<div class="HistoricalNote">[\s\S]*?<\/div>/g, " ")
    .replace(/<span class="wb-invisible">Marginal note:<\/span>/g, "Marginal note: ")
    .replace(/<a class="sectionLabel" id="s-([^"]+)">/g, "<p>\u0002$1\u0002</p><a class=\"x\">")
    .replace(/<div class="Schedule"[\s\S]*?(?=<div class="Schedule"|$)/g, scheduleSections);
  // A section's label sits in its first line; its block starts at the headings and marginal note before it.
  const lines = [];
  for (const raw of body.split(/(?=<h[1-6]\b)/)) {
    const heading = /^<h[1-6]\b/.test(raw);
    const part = /^<h2 class="Part"/.test(raw);
    const parts = linesOf(raw);
    parts.forEach((line, i) => lines.push({ line, heading: heading && i === 0, part: part && i === 0 }));
  }
  return cut(lines.map(({ line, heading, part }) => {
    const m = /^\u0002([^\u0002]+)\u0002$/.exec(line);
    return { line: m ? "" : line, label: m ? m[1] : null, heading, part, note: line.startsWith("Marginal note:") };
  }));
}

// A schedule's numbered sections carry no anchor: each is labelled "Schedule I, 1" as an Ontario schedule's is, and the
// schedule's heading leads its blocks as a Part's does. Its start is labelled too ("Schedule I"), so the section before
// it ends there. A form in it ("FORM 3", its own heading after the schedule's) is labelled "Schedule V, Form 3".
function scheduleSections(schedule) {
  const name = /<span class="scheduleLabel">SCHEDULE ([^<\s]+)/i.exec(schedule)?.[1];
  if (!name) return schedule;
  return schedule
    .replace(/<h2 class="scheduleLabel"/, `<p>\u0002Schedule ${name}\u0002</p><h2 class="Part"`)
    .replace(/<h2 class="scheduleLabel"><span class="scheduleLabel">FORM (\d+)/g,
      (form, number) => `<p>\u0002Schedule ${name}, Form ${number}\u0002</p>${form}`)
    .replace(/<p class="Section"([^>]*)><strong>(\d+(?:\.\d+)*)<\/strong>/g,
      (_, attributes, number) => `<p>\u0002Schedule ${name}, ${number}\u0002</p><p class="Section"${attributes}><strong>${number}</strong>`);
}

// Gives a section label to the line after its marker, then groups the lines into blocks.
function cut(items) {
  const merged = [];
  for (let i = 0; i < items.length; i++) {
    const item = items[i];
    if (item.label !== null) {
      const next = items[i + 1];
      merged.push({ ...next, label: item.label });
      i++;
    } else merged.push(item);
  }
  const starts = [];
  merged.forEach((item, i) => {
    if (item.label === null) return;
    let s = i;
    while (s > 0 && merged[s - 1].label === null && (merged[s - 1].note || merged[s - 1].heading)
      && (starts.length === 0 || s - 1 > starts[starts.length - 1].at)) s--;
    // Only the marginal note and the headings directly before the label belong to it.
    let p = s - 1;
    while (p >= 0 && !merged[p].part) p--;
    starts.push({ at: s, label: item.label, part: p >= 0 ? merged[p].line : "" });
  });
  const blocks = [];
  if (starts.length === 0) return [{ label: "", lines: merged.map(m => m.line) }];
  if (starts[0].at > 0) blocks.push({ label: "", lines: merged.slice(0, starts[0].at).map(m => m.line) });
  starts.forEach((s, k) => {
    const to = k + 1 < starts.length ? starts[k + 1].at : merged.length;
    blocks.push({ label: s.label, part: s.part, lines: merged.slice(s.at, to).map(m => m.line) });
  });
  return blocks;
}

// ---------------------------------------------------------------------------------------------------------------
// e-Laws (the JSON API's html: "section" paragraphs, schedules by "schedule" paragraphs)

/** The blocks of an e-Laws document: [{ label, lines }], a schedule's sections labelled "Schedule X, N". */
export function ontarioBlocks(html) {
  const blocks = [];
  let schedule = "";
  let current = { label: "", lines: [] };
  let headnotes = [];
  const flush = () => { if (current.lines.length) blocks.push(current); };
  for (const m of html.matchAll(/<(p|table)\b([^>]*)>([\s\S]*?)<\/\1>/gi)) {
    const kind = m[1].toLowerCase();
    const cls = /class="([^"]*)"/.exec(m[2])?.[1] ?? "";
    const lines = linesOf(m[0]);
    if (lines.length === 0) continue;
    if (/^schedule(-e)?$/.test(cls)) {
      flush();
      schedule = `Schedule ${/^schedule\s+(\S+)/i.exec(lines[0])?.[1] ?? "?"}`;
      current = { label: "", lines: [] };
      headnotes = [];
      current.lines.push(lines[0]);
    } else if (/^headnote(-e)?$/.test(cls)) {
      headnotes.push(lines.join(" "));
    } else if (cls === "section") {
      flush();
      const number = /^(\d+(?:\.\d+)*)\.?\s/.exec(`${lines[0]} `)?.[1] ?? "?";
      current = { label: schedule ? `${schedule}, ${number}` : number, lines: schedule ? [schedule] : [] };
      for (const h of headnotes) current.lines.push(`Marginal note: ${h}`);
      headnotes = [];
      current.lines.push(...lines);
    } else if (/^TOC/.test(cls)) {
      continue;
    } else {
      // A headnote before anything but a section is the marginal note of the paragraph it leads.
      for (const h of headnotes) current.lines.push(`Marginal note: ${h}`);
      headnotes = [];
      if (/^partnum/.test(cls)) {
        flush();
        current = { label: "", lines: [] };
        schedule = "";
      }
      current.lines.push(...lines);
    }
  }
  flush();
  return blocks;
}

// ---------------------------------------------------------------------------------------------------------------
// Justice Canada LIMS XML (github.com/justicecanada/laws-lois-xml)

const XML_BREAKING =
  /<\/?(?:Heading|MarginalNote|Section|Subsection|Paragraph|Subparagraph|Clause|Subclause|Subsubclause|ContinuedSectionSubsection|ContinuedParagraph|ContinuedSubparagraph|ContinuedClause|ContinuedSubclause|ContinuedDefinition|Definition|FormulaGroup|Formula|FormulaText|FormulaDefinition|FormulaConnector|List|Item|Note|Provision|TableGroup|table|row|title|Schedule|ScheduleFormHeading|TitleText)\b[^>]*>/gi;

function xmlLinesOf(xml) {
  return xml
    .replace(/<HistoricalNote\b[\s\S]*?<\/HistoricalNote>/gi, " ")
    .replace(/<OriginatingRef\b[\s\S]*?<\/OriginatingRef>/gi, " ")
    .replace(/<\/Numerator>\s*<Denominator\b[^>]*>/gi, "/")
    .replace(/<\/entry>/gi, " | ")
    .replace(/<Heading\b[^>]*>([\s\S]*?)<\/Heading>/gi, (_, inner) => {
      const text = normalize(decode(inner.replace(/<[^>]+>/g, " ")));
      return text ? `${ROW}${text}${ROW}` : " ";
    })
    .replace(
      /<Section\b[^>]*>\s*(?:<MarginalNote\b[^>]*>[\s\S]*?<\/MarginalNote>\s*)*<Label\b[^>]*>([^<]*)<\/Label>(?:\s*<Subsection\b[^>]*>\s*(?:<MarginalNote\b[^>]*>[\s\S]*?<\/MarginalNote>\s*)*<Label\b[^>]*>([^<]*)<\/Label>)?/gi,
      (m, lbl, sub) => {
        const notes = [...m.matchAll(/<MarginalNote\b[^>]*>([\s\S]*?)<\/MarginalNote>/gi)]
          .map(n => `Marginal note: ${normalize(decode(n[1].replace(/<[^>]+>/g, " ")))}`)
          .join(ROW);
        const lead = sub ? `${lbl.trim()} ${sub.trim()} ` : `${lbl.trim()} `;
        return `${ROW}\u0002${lbl.trim()}\u0002${ROW}${notes ? notes + ROW : ""}${lead}`;
      },
    )
    .replace(/<MarginalNote\b[^>]*>/gi, "<MarginalNote>Marginal note: ")
    .replace(/<Label\b[^>]*>([^<]*)<\/Label>\s*<Text\b[^>]*>/gi, "$1 ")
    .replace(XML_BREAKING, ROW)
    .replace(/<[^>]+>/g, " ")
    .split(ROW)
    .map(line => normalize(decode(line)).replace(/ \|$/, ""))
    .filter(line => line.length > 0);
}

/** The blocks of a Justice Canada LIMS XML document: [{ label, lines }]. */
export function federalXmlBlocks(xml) {
  const bodyStart = xml.search(/<(?:Body|Schedule)\b/i);
  const content = bodyStart >= 0 ? xml.slice(bodyStart) : xml;
  const blocks = [];
  let current = { label: "", lines: [] };
  const flush = () => { if (current.lines.length) blocks.push(current); };
  for (const line of xmlLinesOf(content)) {
    const m = /^\u0002([^\u0002]+)\u0002$/.exec(line);
    if (m) {
      flush();
      current = { label: m[1], lines: [] };
    } else {
      current.lines.push(line);
    }
  }
  flush();
  return blocks;
}

// ---------------------------------------------------------------------------------------------------------------
// Sources

const annual = /^https:\/\/laws-lois\.justice\.gc\.ca\/eng\/AnnualStatutes\/(\w+)\//;
const federal = /^https:\/\/laws-lois\.justice\.gc\.ca\/eng\/(acts|regulations)\/([^/]+)\//;
const elaws = /^https:\/\/www\.ontario\.ca\/laws\/(statute|regulation)\/(\w+)$/;

/** Where an act's whole text is fetched from. */
export function sourceUrl(act) {
  const url = act.url;
  const a = annual.exec(url);
  if (a) return `https://laws-lois.justice.gc.ca/eng/AnnualStatutes/${a[1]}/FullText.html`;
  const f = federal.exec(url);
  if (f) return `https://raw.githubusercontent.com/justicecanada/laws-lois-xml/main/eng/${f[1]}/${f[2]}.xml`;
  if (elaws.test(url)) return url.replace(elaws, "https://www.ontario.ca/laws/api/v2/legislation/en/doc-search/$1/$2");
  throw new Error(`no source for ${url}`);
}

/**
 * An Act of the year in Justice Canada's repository, where it has one (its file's suffix varies in case; the newest
 * Acts aren't there yet): the Justice Laws Website refuses a script's request for an Act of the year, the repository
 * doesn't.
 */
function annualXmlUrls(act) {
  const a = annual.exec(act.url);
  if (!a) return [];
  const [year, chapter] = a[1].split("_");
  return ["_E.xml", "_e.xml", "_E.XML"].map(suffix =>
    `https://raw.githubusercontent.com/justicecanada/laws-lois-xml/main/annual-statutes-lois-annuelles/en/${year}/${year}-c${chapter}${suffix}`);
}

/** An act's whole text and where it came from: { url, raw, storedAsXml } (a consolidated act's XML is stored as is). */
export async function fetchAct(act) {
  for (const url of annualXmlUrls(act)) {
    const response = await fetch(url, { redirect: "follow" });
    if (response.ok) return { url, raw: await response.text(), storedAsXml: false };
  }
  const url = sourceUrl(act);
  return { url, raw: await fetchText(url), storedAsXml: url.endsWith(".xml") };
}

export async function fetchText(url) {
  let last;
  for (let attempt = 0; attempt < 4; attempt++) {
    try {
      const response = await fetch(url, { redirect: "follow" });
      if (response.ok) return await response.text();
      last = new Error(`${response.status} ${response.statusText}`);
    } catch (error) {
      last = error;
    }
    await new Promise(resolve => setTimeout(resolve, 1500 * (attempt + 1)));
  }
  throw new Error(`${url}: ${last.message}`);
}

const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October",
  "November", "December"];

/** A downloaded act: its version date (ISO), "current to" wording, and blocks. */
export function parse(act, text) {
  if (text.startsWith("{")) {
    const doc = JSON.parse(text);
    const from = new Date(doc.dateFrom);
    const iso = from.toISOString().slice(0, 10);
    // dateFrom is midnight Eastern, so the UTC date is the same day.
    const day = `${MONTHS[from.getUTCMonth()]} ${from.getUTCDate()}, ${from.getUTCFullYear()}`;
    return { date: iso, version: `Consolidation Period: From ${day} to the e-Laws currency date`,
      title: doc.actTitle ?? doc.volume, blocks: ontarioBlocks(doc.content) };
  }
  // An Act of the year (S.C.) as assented to, not consolidated: from the repository its sections ("70." is 70), from
  // the website the whole text in one block.
  const bill = annual.test(act.url)
    ? /<Stages stage="assented-to"><Date><YYYY>(\d+)<\/YYYY><MM>(\d+)<\/MM><DD>(\d+)<\/DD>/.exec(text) : null;
  if (bill) {
    const date = `${bill[1]}-${bill[2].padStart(2, "0")}-${bill[3].padStart(2, "0")}`;
    const blocks = federalXmlBlocks(text).map(b => ({ ...b, label: b.label.replace(/\.$/, "") }));
    return { date, version: `Assented to ${date}`, blocks };
  }
  const assented = annual.test(act.url) ? /Assented to (\d{4}-\d{2}-\d{2})/.exec(text) : null;
  if (assented) {
    const main = /<main\b[\s\S]*<\/main>/i.exec(text);
    return { date: assented[1], version: `Assented to ${assented[1]}`, blocks: [{ label: "", lines: linesOf(main ? main[0] : text) }] };
  }
  if (text.trimStart().startsWith("\uFEFF<?xml") || text.trimStart().startsWith("<?xml")) {
    const current = /lims:current-date="(\d{4}-\d{2}-\d{2})"/.exec(text);
    if (!current) throw new Error(`no lims:current-date in ${act.url}`);
    return { date: current[1], version: `current to ${current[1]}`, blocks: federalXmlBlocks(text) };
  }
  const current = /current to (\d{4}-\d{2}-\d{2})/.exec(text);
  if (!current) throw new Error(`no "current to" date in ${act.url}`);
  return { date: current[1], version: `current to ${current[1]}`, blocks: federalBlocks(text) };
}

/**
 * The section a cited provision key belongs to: "146(8.3)" is "146"; "Schedule 1.1, 10(1)" is "Schedule 1.1, 10";
 * "Schedule I, 2(e)" is "Schedule I, 2"; "Schedule V, Form 3" is itself.
 */
export function sectionOf(key) {
  const s = /^(Schedule [\dIVXLC.]+, )?((?:Form )?\d+(?:\.\d+)*)/.exec(key);
  return s ? `${s[1] ?? ""}${s[2]}` : null;
}

/**
 * The blocks to keep: all for a whole act, else those of the sections the provisions cite and the act's "sections"
 * (read by a reference model or a hand check, cited by no code, so CitationsTest doesn't hold them).
 */
export function keep(act, blocks) {
  if (act.whole) return { blocks, missing: [] };
  const wanted = new Set([...Object.keys(act.provisions).map(sectionOf).filter(Boolean), ...(act.sections ?? [])]);
  // An extract's block leads with the Part it is in, as the Act prints it.
  const kept = blocks.filter(b => wanted.has(b.label)).map(b =>
    b.part && b.lines[0] !== b.part && !b.lines.includes(b.part) ? { ...b, lines: [b.part, ...b.lines] } : b);
  const found = new Set(kept.map(b => b.label));
  return { blocks: kept, missing: [...wanted].filter(s => !found.has(s)) };
}

const FEDERAL_NOTE = "This is not the official version of the law. It is a plain-text copy made from the Justice "
  + "Laws Website (Department of Justice Canada) under the Reproduction of Federal Law Order, for checking this "
  + "project's citations; it is not produced in affiliation with, or with the endorsement of, the Government of "
  + "Canada. Due diligence was taken to reproduce it accurately; for the official text, consult the Justice Laws "
  + "Website or the Canada Gazette.";

const ONTARIO_NOTE = "This is not the official version of the law. It is a plain-text copy of the English text "
  + "served by Ontario's e-Laws (King's Printer for Ontario), for checking this project's citations; for the official "
  + "text, consult e-Laws (www.ontario.ca/laws), which is the authoritative source and may carry later amendments.";

/** The file's text: header, then one block per provision separated by a blank line. */
export function render(name, act, parsed, kept, today) {
  const whole = act.whole === true;
  const head = [
    `Source: ${sourceUrl(act)}`,
    `Act: ${name}`,
    `Version: ${parsed.version}`,
    `Downloaded: ${today}`,
    `Note: ${elaws.test(act.url) ? ONTARIO_NOTE : FEDERAL_NOTE}`,
    whole ? "Contents: the whole text (the amendment history left out; related provisions and amendments not in force kept)."
      : `Contents: an extract of the sections ${kept.blocks.map(b => b.label).join("; ")} only, those the code and the reference files cite (CitationsTest requires their words); the amendment history left out.`,
    "----------------------------------------------------------------------",
  ];
  return `${head.join("\n")}\n\n${kept.blocks.map(b => b.lines.join("\n")).join("\n\n")}\n`;
}

export const fileName = (act, date, ext = "txt") => `${act.law}-${date}.${ext}`;
