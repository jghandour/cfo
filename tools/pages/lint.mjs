// Static lint for the Vue 3 + TypeScript frontend (docs/ui.md):
// - no amber/yellow/orange styling (blue = action/selection, green = funded, red = short/error)
// - desktop only: no max-width @media queries
// - no custom .btn-add button outside components/ui/AddMenuButton.vue
// - no hardcoded province names, codes, or provincial forms/programmes
// - no hardcoded sales tax abbreviations (HST/GST/PST/QST) in views/ or components/
// - numbers formatted through src/lib/format.ts (Money, Rate, Factor, Count, Year)
// - calendar years formatted with Year.format (not Count.format)
// - no duplicated planDateText helpers, stress preset fetch/labels, history.replaceState(null, ...),
//   raw fetch() outside api/client.ts, untyped postJson<unknown/getJson<unknown, <label> wrapping
//   <PlanDateInput>, DataTable year columns missing Year.format, or manual *Request/*Response DTO
//   interfaces in views/, components/, or .ts files
//   node tools/pages/lint.mjs
import { readdirSync, readFileSync, realpathSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { pathToFileURL } from 'node:url';

const FRONTEND = 'frontend/src';
const lineOf = (text, index) => text.slice(0, index).split('\n').length;

export function lintFile(file, text) {
  const problems = [];
  const report = (index, rule) => problems.push(`${file}:${lineOf(text, index)}: ${rule}`);
  const each = (pattern, rule, keep = () => true) => {
    for (const m of text.matchAll(pattern)) {
      if (keep(m)) report(m.index, rule);
    }
  };

  each(
    /\b(text|bg|border)-warning\b|warning-emphasis|#f59e0b|#d97706|#fef3c7/gi,
    'no amber: green funded or done, red short or over a limit',
  );

  if (file.endsWith('.vue') || file.endsWith('.css')) {
    each(
      /@media[^{]*(?:max-width\s*:|\bwidth\s*<=)/gi,
      'desktop only (docs/ui.md): no max-width @media queries',
    );
  }

  if (file !== 'components/ui/AddMenuButton.vue') {
    each(
      /:?class=(?:"[^"]*(?<![\w-])btn-add(?![\w-])|'[^']*(?<![\w-])btn-add(?![\w-])|\{\s*['"]btn-add['"])|\.btn-add(?![\w-])/g,
      'no custom .btn-add button: use <AddMenuButton>',
    );
  }

  if (!file.endsWith('.css')) {
    each(
      /\b(Alberta|British\s+Columbia|Manitoba|New\s+Brunswick|Newfoundland(?:\s+and\s+Labrador)?|Nova\s+Scotia|Northwest\s+Territories|Nunavut|Ontario\w*|Prince\s+Edward\s+Island|Qu[eé]bec|Saskatchewan|Yukon)\b/gi,
      'no province written in: read province names from /api/v1/names and /years',
    );
    each(
      /\b(LTT|OHP|OTB|ON428|ON479|T3ON|EHT|GAINS|LIFT|OCB|OEPTC|OSTC|NOEC|TD1ON|ON-BEN|OBCA|SLRA|EATA|T2SCH500|Schedule\s+(?:500|504|508)|TA\s+2007|9955E|2272E|2262E)\b/g,
      'no provincial form or programme abbreviation written in',
    );
    each(
      /\b(Trillium|health\s+premium)\b|ON\(S2\)|ON\(S11\)|\b5006-/gi,
      'no provincial form or programme name written in',
    );
    each(
      /(?<!_type\s*===\s*)(['"])(?:CA-)?(?:AB|BC|MB|NB|NL|NS|NT|NU|ON|PE|QC|SK|YT)\1/g,
      'no province code literal written in: read province codes from the API',
    );
    if (file.startsWith('views/') || file.startsWith('components/')) {
      each(
        /\b(HST|GST|PST|QST)\b/g,
        'no hardcoded sales tax abbreviation: read via salesTaxName(...) from stores/sources.ts',
      );
    }
    if (file !== 'lib/format.ts' && !file.startsWith('components/ui/')) {
      each(
        /\.toFixed\(|\.toLocaleString\(|Intl\.NumberFormat/g,
        'numbers shown through src/lib/format.ts (Money, Rate, Factor, Count, Year)',
      );
    }
    each(
      /Count\.format\([^)]*(?:\b(?:year|asOfYear|businessLimitYear|terminationYear|firstYear|lastYear|contributionPeriodEnd|maximumParticipationPeriodEnd)\b|[a-z](?<!Per|In)Year\b)/g,
      'format calendar years with Year.format from src/lib/format.ts (not Count.format)',
    );
    if (file !== 'lib/planDate.ts') {
      each(
        /\b(?:function|const|let|var)\s+planDateText\b/g,
        'do not duplicate planDateText: use formatPlanDate from @/lib/planDate',
      );
    }
    each(
      /\bhistory\.replaceState\(\s*(?:null|undefined)\b/g,
      'do not wipe history state with replaceState(null, ...): pass window.history.state',
    );
    if (file !== 'stores/planStore.ts') {
      each(
        /\/api\/v1\/simulations\/stress\/presets|\b(?:const|let|var)\s+(?:STRESS_)?PRESET_LABELS\b/g,
        'use loadStressPresets / stressPresetLabel from @/stores/planStore',
      );
    }
    if ((file.startsWith('views/') || file.startsWith('components/') || file.endsWith('.ts')) && file !== 'lib/useCalculator.ts') {
      each(
        /^\s*(?:export\s+)?interface\s+\w*(?:Request|Response)\b/gm,
        "no manual *Request/*Response DTO interface: use components['schemas'] from @/api/schema",
      );
    }
    if (file !== 'api/client.ts') {
      each(
        /\bfetch\s*\(/g,
        'no raw fetch(): use getJson / postJson / putJson / deleteJson / getText from @/api/client',
      );
    }
    each(
      /\b(?:postJson|getJson|putJson)\s*<\s*(?:unknown\b|[^,>]+,\s*unknown\b)/g,
      'do not pass unknown as a request/response generic to postJson/getJson/putJson: use typed schema generics',
    );
    if (file.endsWith('.vue')) {
      each(
        /<label\b[^>]*>(?:(?!<\/label>)[\s\S])*?<PlanDateInput\b/g,
        'do not wrap multi-control <PlanDateInput> inside <label>: use <div class="field"> with aria-label',
      );
      each(
        /\{\s*key:\s*['"]year['"][^}]*\}/g,
        'DataTable year column must format with Year.format (or fmtYear)',
        (m) => !/\bformat\s*:/.test(m[0]),
      );
      if (file.startsWith('views/') || file.startsWith('components/')) {
        each(
          /(?<![\w$])-\s*\(\s*[a-zA-Z_][\w$?.]*\.[a-zA-Z_]/g,
          'no UI math: expose signed outflow fields from the API instead of negating amounts in the UI',
        );
        each(
          /\bv-if="[^"]*\.(?:familyShares|trustDistributions|afterTaxEstate|totalTax|probateTax|taxOnShares|owedToCorporations|netTax|shortfall|capitalGain|taxableIncome)\s*"/g,
          'no truthiness/zero checks on Money fields in v-if: expose an explicit boolean flag on the API response',
        );
      }
    }
  }

  return problems;
}

if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) {
  const files = [];
  const walk = (dir) =>
    readdirSync(dir).forEach((name) => {
      const path = join(dir, name);
      if (statSync(path).isDirectory()) {
        if (name !== '__tests__') walk(path);
      } else if (/\.(vue|ts|css)$/.test(name) && name !== 'schema.d.ts') {
        files.push(relative(FRONTEND, path).replaceAll('\\', '/'));
      }
    });
  walk(FRONTEND);

  const problems = files.flatMap((file) => lintFile(file, readFileSync(join(FRONTEND, file), 'utf8')));

  problems.forEach((p) => console.log(p));
  console.log(
    problems.length
      ? `FAIL ${problems.length} breaks of the frontend rules`
      : `ok   ${files.length} frontend files keep the UI rules`,
  );
  process.exit(problems.length ? 1 : 0);
}
