# Pages

The rules every page follows (The rules, below) and how the frontend is built. What a script can check of them is
`tools/pages/lint.mjs` (run by `tools/check.sh --pages`, no app needed): a break fails it with its file and line.

## The rules

- A calculator has a page only when the owner asks for one; its endpoint, MCP tool and guide section come with it either
  way. No page work is offered on its own.
- One way of doing each thing (a card, help, a date, a button, a layout) on every view, the plan and the calculators'
  alike: a control is changed in its shared component (`frontend/src/components/ui/`) and everywhere it's used, in the
  same change, never one view left on the old pattern.
- Desktop only: no phone-width layout, CSS or checks.
- Inputs a browser remembered under an older shape aren't upgraded: the user enters them again.
- No math in the UI: no arithmetic, totals, averages, deflating, unit conversions or comparisons on amounts and rates.
  Every number the page shows, and every choice that depends on one (wording such as "saves" or "costs", a row hidden
  when it's zero), comes in the response; if it isn't there, add it to the API. What an amount means is the API's, as a
  flag decided once with `Money.isZero` (`funded`, `partial`, `overLimit`, `instalmentsDue`); only how it looks is the
  page's.
- Input summary chips follow the same no-math rule: input views that show live KPI summaries (`Income`, `Accounts`,
  `Debts & Loans`, `Spending & Savings`) call debounced backend summary endpoints
  (`POST /api/v1/projections/input-summary` and `POST /api/v1/budget/summary`) rather than summing rows in the browser.
- Amounts, rates, factors, counts and calendar years are shown only through `Money`, `Rate`, `Factor`, `Count` and
  `Year` (`frontend/src/lib/format.ts`; calendar years use `Year.format` without thousands grouping, never
  `Count.format`) with tabular numerals (`tabular-nums`) on every financial figure, and edited only through
  `<MoneyInput>`, `<RateInput>` and `<FactorInput>`, the one place for display rules.
- The UI lives in `frontend/` (**Vite + Vue 3 + TypeScript** with OpenAPI-generated types in
  `frontend/src/api/schema.d.ts` from `/v3/api-docs`, ECharts, and design tokens in `frontend/src/styles/tokens.css`),
  built into `frontend/dist/` (served at `/` locally and packed into `static/` by `./mvnw package`). When backend
  request/response DTOs change, regenerate `schema.d.ts` via `npm --prefix frontend run api:types` against a running
  app.
- Progressive disclosure uses three tiers rather than one `More (N)` dump: Tier 1 core inputs always visible, Tier 2
  topic tabs or optional modules (`Property`, `Debts & Loans`, `Businesses`, `Trusts`, `Insurance`), and Tier 3 a small
  collapsed `<AdvancedToggle>` per tab for rare statutory overrides.
- Complex entities use an **entity selector + horizontal tabbed workspace** (`<EntitySelector>`); tabular lists
  (`Income`, `Spending & Savings`, `Debts & Loans`, `Household` dependants, and the shared business/corporate sub-tables
  `RunningCostsTable` and `CorpDividendsTable`) use `<DataTable>` with a **docked right inspector drawer**
  (`<InspectorDrawer>`) and no duplicated fields below the table. Data tables everywhere (inputs, results, calculators,
  and Books checklists such as `Filings`) share `<DataTable>` (sortable, searchable, column visibility/ordering, row
  selection, and CSV export); inline editable worksheets (`T2 Check & Balances` comparison and `GIFI Statements`
  Schedule 100 / 125 grids) use compact structured tables with embedded `<MoneyInput>` cells.
- Saved plans on disk are accessed only through `/api/v1/plans` (`GET`, `PUT`, `DELETE`) when `financial.plans.enabled`
  is true (default `true`; set `false` for stateless deployments, which omits `LocalPlansController` so the UI hides
  server-saved plan actions); the `plans/` folder is never exposed as static files. The example plan
  (`src/main/resources/ui/planning/example.json`, served at `/planning/example.json`) is always available.
- A change under `frontend/` is done only when `node tools/pages/lint.mjs` (enforcing the static UI, formatting,
  province, API-client, and DTO rules above), `node --test tools/pages/lint.test.mjs`, `npm --prefix frontend test`
  (Vitest unit and 27-view smoke-mount tests), and `npm --prefix frontend run build`
  (`vue-tsc --noEmit -p tsconfig.app.json && vite build`) pass. `tools/check.sh` runs all four whenever `frontend/` or
  `tools/pages/` changes. Headless browser E2E testing is deferred.

## Information architecture & navigation

The application opens into a single shell (`AppShell`) with three top-bar text workspaces (`Plan`, `Books`,
`Calculators`) plus the `(?)` Guide button on the right, replacing any separate home dashboard:

- **Plan workspace** (5 sidebar groups in `PlanSidebar.vue`):
  1. `Setup`: `Household` (default landing view).
  2. `Cash Flow`: `Income`, `Spending & Savings`.
  3. `Holdings & Entities`: `Accounts`, optional `Property`, optional `Debts & Loans`, optional `Businesses`, optional
     `Trusts`, optional `Insurance`.
  4. `Projection`: `Rates`, `Strategy`.
  5. `Results`: `Overview` (`ResultsView`), `Stress Test`, `Optimize`, `Compare` (`CompareView`). Optional modules stay
     hidden in the sidebar until toggled on via `+ Add module` or auto-enabled when a loaded plan contains data for
     them.
- **Books workspace** (`BooksSidebar.vue`, standalone from `Plan`, backed by `/api/v1/books` when enabled):
  1. `T2 Check & Balances` (`BooksReconcileView`, `POST /api/v1/accounting/reconcile`): compares calculated corporate
     tax and notional accounts against the accountant's filed return, computes `nextOpening` carry-forwards, and offers
     an explicit `Carry opening to plan` header action.
  2. `Filings` (`BooksFilingsView`, `POST /api/v1/accounting/compliance`): event-driven statutory filing checklist with
     completion tracking and CSV export.
  3. `Minute Book` (`BooksMinuteBookView`, `POST /api/v1/accounting/compliance`): annual and event-triggered corporate
     minute-book resolutions with statute citations and completion tracking.
  4. `GIFI Statements` (`BooksGifiView`, `POST /api/v1/accounting/gifi`): Schedule 100 balance sheet and Schedule 125
     income statement with whole-dollar rounding, balance check, and Schedule 1 Line A check.
- **Calculators workspace** (3 sidebar groups in `CalculatorsSidebar.vue`, **8 standalone calculators**):
  1. `Personal & Benefits`: `Personal Tax`, `CPP`, `OAS`.
  2. `Registered Accounts`: `TFSA`, `FHSA`, `RESP`.
  3. `Business`: `Passive Income`, `Payroll`. Other calculators (including `Corporate tax` and `GIS`) are API, MCP, and
     CLI-only with no standalone page.
- **Guide view** (`GuideView.vue`, opened via the `(?)` button): renders `GET /api/v1/guide` and
  `GET /api/v1/guide/sections/<area>/<section>?format=html` in-app.

## Plan lifecycle & error routing

- **Startup fallback:** on load, `bootstrapPlan()` restores the last active plan from `localStorage`, else loads
  `GET /api/v1/plans/local-plan.json` if present, else loads `/planning/example.json`.
- **Plan switcher (`AppHeader.vue`):** when `financial.plans.enabled` is true, lists, refreshes, opens, or deletes
  `Saved plans` (`/api/v1/plans`), saves (`Save` / `Save as…` via `PUT /api/v1/plans/{file}`), and offers
  `Reload from disk` for a server-backed plan; always offers `Duplicate`, `Rename`, `New / Open` (`Open example plan`,
  `New blank plan`), and `Backup` (`Import plan…`, `Export plan` JSON).
- **Forecast action (`ForecastButton.vue`):** single primary CTA in the top bar (`Forecast` with blue primary fill and
  dirty indicator when edits need forecasting, neutral with green check when up to date, `Forecasting…` while running)
  and `Ctrl+Enter` / `⌘+Enter` shortcut.
- **Error routing:** validation errors returned by `/api/v1/projections` are mapped by field path through
  `locateErrorView()` in `planStore.ts` to mark affected sidebar items and jump directly to the view owning the error.

## Frontend structure

`frontend/src/` is a single-page Vue 3 + TypeScript application served from `frontend/dist/` (or `http://localhost:5173`
with Vite hot reload against a running backend on `:8080`):

- `api/`: typed fetch client (`client.ts`) and OpenAPI-generated types (`schema.d.ts`).
- `stores/`: reactive state for navigation (`navigation.ts`), the active plan and projection (`planStore.ts`),
  side-by-side plan/stress/optimizer comparisons (`compareStore.ts`), standalone corporate books (`booksStore.ts`),
  form-line and reference metadata (`sources.ts`), and theme/form-lines toggle (`theme.ts`).
- `lib/`: display formatters (`format.ts` — `Money`, `Rate`, `Factor`, `Count`, `Year`, `Day`, `Month`, `enumLabel`),
  CSV export (`csv.ts`), holdings and optimizer helpers (`holdings.ts`, `optimizeLevers.ts`), plan-date and plan-amount
  helpers (`planDate.ts`, `planAmount.ts`), and the shared calculator composable (`useCalculator.ts`).
- `components/shell/`: top bar (`AppHeader.vue`), layout shell (`AppShell.vue`), 5-group Plan sidebar
  (`PlanSidebar.vue`), Books corporation & fiscal-year sidebar (`BooksSidebar.vue`), 3-group Calculators sidebar
  (`CalculatorsSidebar.vue`), and 3-state forecast action (`ForecastButton.vue`).
- `components/ui/`: shared primitives (`PageHeader`, `SectionCard`, `AddMenuButton`, `DataTable`, `MoneyInput`,
  `RateInput`, `FactorInput`, `PlanDateInput`, `PlanDatePill`, `EntitySelector`, `InspectorDrawer`, `AdvancedToggle`,
  `FormLineBadge`, `ProblemAlert`, `EChart`).
- `components/plan/`: shared plan-entity editors and sub-tables (`HoldingsEditor.vue`, `CorpDividendsTable.vue`,
  `RunningCostsTable.vue`).
- `views/plan/`: all 15 Plan views (`ResultsView`, `HouseholdView`, `IncomeView`, `SpendingView`, `AccountsView`,
  `PropertyView`, `DebtsView`, `BusinessesView`, `TrustsView`, `InsuranceView`, `RatesView`, `StrategyView`,
  `StressTestView`, `OptimizeView`, `CompareView`).
- `views/books/`: all 4 Books views (`BooksReconcileView`, `BooksFilingsView`, `BooksMinuteBookView`, `BooksGifiView`).
- `views/calculators/`: all 8 standalone calculator views (`PersonalTaxCalcView`, `CppCalcView`, `OasCalcView`,
  `TfsaCalcView`, `FhsaCalcView`, `RespCalcView`, `PassiveIncomeCalcView`, `PayrollCalcView`).
- `views/GuideView.vue`: in-app guide viewer.

## Conventions

- A province is the result's: its name comes from the response (a provincial part's `_type`, or its `province`) through
  `/api/v1/names`, and before a result from the calculator's own years (`useCalculator`'s `defaultProvince`);
  "Provincial" when the results are from more than one province. Never "Ontario" written in. A province's own lines and
  notes are keyed on it; a page states no province's rate, threshold or date, which come in the response or stay in the
  guide.
- Form lines: an amount's form line or statute shows beside its input's label and its result's row as an inline subtle
  `<FormLineBadge>` pill ("T1 23600", "ITA s. 63(1)"), from `GET /api/v1/sources/{operationId}` through `sources.ts`,
  the form's and act's names from `GET /api/v1/names`; none for the planner's own figure or a given one. The header's
  Form lines toggle hides every one (`data-form-lines` on `<html>`, by `theme.ts`, remembered); on by default.
- Plan dates: relative lifecycle dates (Start, Retirement, Age N, Death, or fixed calendar dates) are edited through
  `<PlanDateInput>` and summarized in tables with `<PlanDatePill>`.
- Calculators recalculate automatically after an input changes (`useCalculator`).
- Nominal/Real: views with amounts over several years (Plan Results, Stress Test, CPP, OAS) offer a Nominal / Real
  switch; one choice remembered, default nominal. Single-year calculators have none.
- Money inputs are `<MoneyInput>`, rates `<RateInput>` and factors `<FactorInput>`: shown as $1,234,567 (cents only when
  there are some), 2.5 with a % suffix (so a percent isn't typed as a fraction) and 0.7, plain while being edited;
  `v-model` is the number as the API has it (a rate as its fraction, 0.025), `null`/`undefined` when empty.
- Accessible: every input has a label or `aria-label`, every view's title is its `h1` (`<PageHeader>`), and colours meet
  WCAG AA.
- Labels and choices are in sentence case ("Chequing", "Group RRSP", "Non-eligible"); API enum values are shown through
  `enumLabel`, never raw.
- Charts are ECharts (`<EChart :option>`), their numbers formatted through `format.ts` (No math, above), and redraw on
  resize via `ResizeObserver`.

## Layout & visual system

- Calm, high-trust light-first theme: cool slate canvas, crisp white cards, hairline borders, and `tabular-nums` on all
  amounts, rates, and counts.
- Nothing scrolls sideways except wide results tables (year by year). Plan inputs and results are full-width views
  within `AppShell`. Simple calculators (`TFSA`, `FHSA`, `RESP`, `CPP`, `OAS`, `Passive income`) use a side-by-side
  input/summary layout; complex calculators (`Personal tax`, `Payroll`) use full-width tabbed inputs with a summary bar.
- Every card with a title is a `<SectionCard>`: the title a short noun phrase in sentence case without an article,
  optional subtitle, and card actions on the right ("Add account": every add button names what it adds). Pages,
  sub-sections, and empty states that can add more than one type or choose from a discrete list of entities use a single
  `<AddMenuButton>` dropdown (`variant="secondary" size="sm"` inside sub-sections) rather than separate selects or
  multiple add buttons.
- A coloured border or text status means something, and only two things: green or red is a status the API decided
  (funded or short, ok or over limit); blue is action or selection (active nav, selected row, primary CTA). Everything
  else uses the neutral surface and border tokens; **no amber**.

## Help

Three places, and only these: the label, a hint under the input, and the guide (`src/main/resources/guide/`). No
tooltips that explain: not on inputs, result rows or column headers, and no paragraphs under results on how a rule works
(each result card links to its guide section instead). A tooltip only names what a button or a link does, a stress
case's description, and an amount's form line or statute (`<FormLineBadge>`).

- A label names the input in a few words, as the form or statement does where there is one.
- A field's hint is one short line under its input, and only for what the person needs while typing: where the number
  comes from ("Notice of assessment: RRSP deduction limit", "T4 box 14"), what to type when the label can't say it ("Per
  year, before HST"), or what a choice does when its options can't. Most fields have none.
- What an empty input means is its placeholder, in sentence case ("None", "For life", "Inflation + 1%"); a select's
  empty choice says it ("Default: the primary will").
- The guide is Markdown, `src/main/resources/guide/<area>/<section>.md` (the areas `general`, `planning`, `personal`,
  `corporate`, `payroll`, `hst`, `estate`, `capital`, `realty`, `accounting`), a section a file: front matter `title`,
  `order` and `operations` (the operationIds it documents, each in exactly one section), a defined term a
  `### Term {#id}` heading whose id pages link to, `::: page` / `::: api` blocks for text only the pages' or only the
  API's readers need (the rest shared); a section may close with `## Fields`, a list of
  ``- `<Schema>.<property>`: <text>`` items, one for each request property whose meaning its form line doesn't say
  (docs/api.md, The OpenAPI spec): the Markdown guide (MCP and CLI) shows it as the section's list of fields and the
  spec carries each text as its property's description, while HTML rendering omits `## Fields` and hides `::: api`-only
  sections (`audience=page`) so web users don't see raw API schema properties or CLI instructions. Structured Scope
  entries (`src/main/resources/scope/*.json`) render as a collapsed "What's not covered" block in HTML without internal
  IDs or roadmap pointers. `app.guide` renders it (docs/architecture.md); an edit shows without a build when the app
  runs in the project, else after one.
- Its dollar and percent figures each say where they come from (`GuideFiguresTest`): `{ref <file>:<path>}` names the
  reference file and path (`{year}` the latest year's; `scale=` for a multiple of it, `as=` how it's written), filled in
  from the file when the section is rendered; `{source "<where from>": $3,000}` a figure the reference data doesn't
  hold; `{example $3,000}` an illustration.
- Everything else (how a rule works, why, its exceptions, the statute) is in the guide.
