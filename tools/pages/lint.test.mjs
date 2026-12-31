// Unit tests for tools/pages/lint.mjs:
//   node --test tools/pages/lint.test.mjs
import assert from 'node:assert/strict';
import test from 'node:test';
import { lintFile } from './lint.mjs';

test('rule 1: forbids max-width @media queries in .vue and .css files', () => {
  assert.equal(lintFile('styles/app.css', '@media (max-width: 768px) { .a { display: none; } }').length, 1);
  assert.equal(lintFile('views/plan/Foo.vue', '<style>@media screen and (max-width: 900px) {}</style>').length, 1);
  assert.equal(lintFile('styles/app.css', '@media (width <= 768px) {}').length, 1);
  assert.equal(lintFile('styles/app.css', '@media (prefers-reduced-motion: reduce) {}').length, 0);
});

test('rule 2: forbids hardcoded HST/GST/PST/QST in views/ and components/', () => {
  assert.equal(lintFile('views/plan/BusinessesView.vue', '<span>HST revenue</span>').length, 1);
  assert.equal(lintFile('components/Foo.vue', 'const label = "GST/PST";').length, 2);
  assert.equal(lintFile('views/plan/BusinessesView.vue', 'const x = "QST";').length, 1);
  assert.equal(lintFile('views/plan/BusinessesView.vue', 'type Hst = components["schemas"]["Hst"]; const r = corp.hst;').length, 0);
  assert.equal(lintFile('lib/format.ts', 'const KNOWN = { HST: "HST" };').length, 0);
});

test('rule 3: forbids Count.format on calendar year fields', () => {
  assert.equal(lintFile('views/plan/ResultsView.vue', '{{ Count.format(y.year) }}').length, 1);
  assert.equal(lintFile('views/calculators/CppCalcView.vue', '{{ Count.format(s.firstYear) }}').length, 1);
  assert.equal(lintFile('views/calculators/TfsaCalcView.vue', '{{ Count.format(r.asOfYear) }}').length, 1);
  assert.equal(lintFile('views/calculators/RespCalcView.vue', '{{ Count.format(r.contributionPeriodEnd) }}').length, 1);
  assert.equal(lintFile('views/calculators/FhsaCalcView.vue', '{{ Count.format(r.maximumParticipationPeriodEnd) }}').length, 1);
  assert.equal(lintFile('views/plan/StressTestView.vue', '{{ Count.format(c.history.worstStartYear) }}').length, 1);
  assert.equal(lintFile('views/plan/StressTestView.vue', '{{ Count.format(c.history.startYears) }}').length, 0);
  assert.equal(lintFile('views/plan/IncomeView.vue', '{{ Count.format(p.paymentsPerYear) }}').length, 0);
  assert.equal(lintFile('views/plan/IncomeView.vue', '{{ Count.format(p.daysInYear) }}').length, 0);
  assert.equal(lintFile('views/plan/ResultsView.vue', '{{ Count.format(years.length) }}').length, 0);
  assert.equal(lintFile('views/plan/ResultsView.vue', '{{ Year.format(y.year) }}').length, 0);
});

test('rule 4: forbids duplicated planDateText helpers outside lib/planDate.ts', () => {
  assert.equal(lintFile('views/plan/SpendingView.vue', 'function planDateText(d: PlanDate) { return ""; }').length, 1);
  assert.equal(lintFile('views/plan/IncomeView.vue', 'const planDateText = (d: PlanDate) => "";').length, 1);
  assert.equal(lintFile('lib/planDate.ts', 'function planDateText() { return ""; }').length, 0);
});

test('rule 5: forbids history.replaceState(null, ...)', () => {
  assert.equal(lintFile('views/GuideView.vue', "window.history.replaceState(null, '', '/guide#x');").length, 1);
  assert.equal(lintFile('views/GuideView.vue', "window.history.replaceState(window.history.state, '', '/guide#x');").length, 0);
});

test('rule 6: forbids duplicate stress preset fetch or PRESET_LABELS outside stores/planStore.ts', () => {
  assert.equal(lintFile('views/plan/StressTestView.vue', "getJson('/api/v1/simulations/stress/presets')").length, 1);
  assert.equal(lintFile('views/plan/OptimizeView.vue', 'const PRESET_LABELS = {};').length, 1);
  assert.equal(lintFile('views/plan/OptimizeView.vue', 'const STRESS_PRESET_LABELS = {};').length, 1);
  assert.equal(
    lintFile(
      'stores/planStore.ts',
      "export const STRESS_PRESET_LABELS = {}; getJson('/api/v1/simulations/stress/presets');",
    ).length,
    0,
  );
});

test('rule 7: forbids custom .btn-add outside components/ui/AddMenuButton.vue', () => {
  assert.equal(lintFile('views/plan/AccountsView.vue', '<button class="btn-add">Add</button>').length, 1);
  assert.equal(lintFile('views/plan/AccountsView.vue', '<button class="btn btn-add sm">Add</button>').length, 1);
  assert.equal(lintFile('views/plan/AccountsView.vue', `<button :class="['btn-add']">Add</button>`).length, 1);
  assert.equal(lintFile('styles/tokens.css', '.btn-add { color: blue; }').length, 1);
  assert.equal(lintFile('views/plan/AccountsView.vue', '<button class="btn-add-menu">Add</button>').length, 0);
  assert.equal(lintFile('components/ui/AddMenuButton.vue', '<button class="btn-add">Add</button>').length, 0);
});

test('rule 8: forbids manual *Request / *Response DTO interfaces in views/, components/, and .ts files', () => {
  assert.equal(lintFile('views/plan/OptimizeView.vue', 'interface OptimizeRequest {\n  plan: unknown;\n}').length, 1);
  assert.equal(lintFile('views/calculators/TfsaCalcView.vue', 'export interface TfsaResponse {\n  room: number;\n}').length, 1);
  assert.equal(lintFile('components/plan/Foo.vue', 'interface FooRequest {\n  id: string;\n}').length, 1);
  assert.equal(lintFile('stores/fooStore.ts', 'export interface FooResponse {\n  ok: boolean;\n}').length, 1);
  assert.equal(lintFile('views/plan/OptimizeView.vue', 'interface CandidateRow {\n  id: string;\n}').length, 0);
  assert.equal(lintFile('lib/useCalculator.ts', 'export interface CalculatorYearsResponse {\n  years: number[];\n}').length, 0);
});

test('rule 10: forbids raw fetch() outside api/client.ts', () => {
  assert.equal(lintFile('views/plan/CompareView.vue', "const res = await fetch('/api/v1/plans/a.json');").length, 1);
  assert.equal(lintFile('stores/planStore.ts', "await fetch('/api/v1/x');").length, 1);
  assert.equal(lintFile('api/client.ts', "const response = await fetch(path, { method: 'GET' });").length, 0);
});

test('rule 11: forbids postJson/getJson/putJson with unknown generic', () => {
  assert.equal(lintFile('stores/compareStore.ts', "postJson<unknown, ProjectionResponse>('/api/v1/x', body)").length, 1);
  assert.equal(lintFile('stores/compareStore.ts', "postJson<CompareRequest, unknown>('/api/v1/x', body)").length, 1);
  assert.equal(lintFile('stores/planStore.ts', "putJson<unknown>('/api/v1/x', body)").length, 1);
  assert.equal(lintFile('stores/planStore.ts', "getJson<unknown>('/api/v1/x')").length, 1);
  assert.equal(lintFile('stores/compareStore.ts', "postJson<CompareRequest, ProjectionComparison>('/api/v1/x', body)").length, 0);
});

test('rule 12: forbids <label> wrapping <PlanDateInput>', () => {
  assert.equal(
    lintFile('components/plan/CorpDividendsTable.vue', '<label class="field"><span>Starts</span><PlanDateInput /></label>').length,
    1,
  );
  assert.equal(
    lintFile('components/plan/CorpDividendsTable.vue', '<div class="field"><span>Starts</span><PlanDateInput /></div>').length,
    0,
  );
});

test('rule 13: flags DataTable year columns missing format', () => {
  assert.equal(
    lintFile('views/plan/ResultsView.vue', "{ key: 'year', label: 'Year', value: (y) => y.year }").length,
    1,
  );
  assert.equal(
    lintFile('views/plan/ResultsView.vue', "{ key: 'year', label: 'Year', value: (y) => y.year, format: fmtYear }").length,
    0,
  );
});

test('rule 14: forbids UI negation and bare v-if truthiness on Money fields', () => {
  assert.equal(
    lintFile('views/plan/ResultsView.vue', 'items.push({ value: -(e.probate?.tax ?? 0) });').length,
    1,
  );
  assert.equal(
    lintFile('views/plan/ResultsView.vue', '<span v-if="selectedDependantTotals?.trustDistributions">Trust</span>').length,
    1,
  );
  assert.equal(
    lintFile('views/plan/ResultsView.vue', '<span v-if="selectedDependantTotals?.hasTrustDistributions">Trust</span>').length,
    0,
  );
  assert.equal(
    lintFile('views/plan/ResultsView.vue', '<span v-if="row.shortfall != null">Short</span>').length,
    0,
  );
});

test('rule 9: forbids any Canadian province/territory name, code, or provincial term', () => {
  assert.equal(lintFile('views/plan/HouseholdView.vue', 'const p = "Quebec";').length, 1);
  assert.equal(lintFile('views/plan/HouseholdView.vue', 'const p = "British Columbia";').length, 1);
  assert.equal(lintFile('views/plan/HouseholdView.vue', "const code = 'BC';").length, 1);
  assert.equal(lintFile('views/plan/HouseholdView.vue', "const code = 'CA-QC';").length, 1);
  assert.equal(lintFile('views/plan/ResultsView.vue', '<span>Schedule 504</span>').length, 1);
  assert.equal(lintFile('views/plan/ResultsView.vue', '<span>health premium</span>').length, 1);
  assert.equal(lintFile('views/plan/ResultsView.vue', '<span>TA 2007</span>').length, 1);
  assert.equal(lintFile('views/plan/HouseholdView.vue', "if (x._type === 'ON') {}").length, 0);
});
