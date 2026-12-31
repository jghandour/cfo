# Canadian Family Office

CFO (Canadian Family Office) models a Canadian household and its corporations: their tax, benefits and plans (built for
every province; Ontario's rules are the only ones in so far). Calculators for each tax and benefit, worked out as CRA
and ESDC do, and a planning engine: a plan goes in, its projection year by year comes out. Projections are stateless
(nothing is stored on the server when forecasting); optional local JSON saves (`plans/`, `books/`) can be disabled with
`financial.plans.enabled=false` and `financial.books.enabled=false`. The Vue 3 SPA has Plan, Books, and Calculators
workspaces plus a Guide view.

## Running it

Java 25 (`.sdkmanrc`; `sdk env`) and Node 22+, then:

```
tools/run.sh
```

This delegates to `tools/build-ui.sh` to install frontend dependencies if missing and rebuild `frontend/dist`, then
starts the Spring Boot app with `-Pfast` (skipping Error Prone, NullAway, formatting, and test compilation for fast
local startup; `tools/check.sh` and CI still run the full build). Pass `--port <port>` (or set `PORT`) to run on a port
other than 8080. To rebuild only the UI without restarting Spring Boot, run `tools/build-ui.sh` (pass `--skip-install`
to skip `npm install`).

To run the steps by hand:

```
npm --prefix frontend install && npm --prefix frontend run build
./mvnw spring-boot:run
```

The UI is at http://localhost:8080 (or run `npm --prefix frontend run dev` at http://localhost:5173 with hot reload
against the running backend). The plan view opens on the last plan run in the browser, else `local-plan.json` via
`/api/v1/plans` if present, else `/planning/example.json`. The API takes the same JSON the UI sends:

```
curl -X POST localhost:8080/api/v1/projections -H 'Content-Type: application/json' \
  -d @src/test/resources/scenarios/projections/household/couple-survivor/request.json
```

`./mvnw test` runs the backend tests; `npm --prefix frontend test` runs the frontend Vitest suite; `tools/check.sh` is
what to run before a push.

An AI assistant connects to the MCP server at `http://localhost:8080/mcp` (in Claude Code:
`claude mcp add --transport http cfo http://localhost:8080/mcp`).

From a shell, `cfo` calls each endpoint by its operationId (`src/main/dist/bin/cfo`, or `bin/cfo` in
`target/cfo-<version>-cfo.tar.gz`, which `./mvnw package` makes; it needs `sh`, `curl` and Java 25):

```
cfo --list
cfo personal-tax -f src/test/resources/scenarios/personal-tax/adoption-expenses/request.json
cfo personal-tax-marginal-rates --year 2026 --age 67
cfo help personal-tax
```

`cfo help` lists the guide's sections (what each input means); `cfo help <command>` or `cfo help <area>/<section>`
prints one as Markdown, and `--year 2026` shows that year's reference figures.

The answer goes to stdout; a 400's errors to stderr with exit 1, anything else wrong exit 2. With no `CFO_URL` it uses
its own app on `CFO_PORT` (8765), started in the background on the first command (`./mvnw package` first in the project)
and stopped after `CFO_IDLE` (an ISO-8601 duration, default `PT30M`, e.g. `PT1H`) without a request, or by `cfo stop`;
`CFO_URL=http://localhost:8080` calls the app already running. Its pid and log are in `~/.cache/cfo/`; `cfo serve` runs
the app in the foreground and `cfo stop` stops it. A body is `-f <file>`, `-f -` reading stdin (only when asked, so a
shell whose stdin never closes isn't waited on); `--name value` is a query parameter and a positional argument a path
variable. docs/architecture.md, `app`, has the design.

## What it does

- **The projection** (`POST /api/v1/projections`): models a household and its corporations year by year (each
  corporation on its own `taxYearEnd`, defaulting to December 31): incomes, government benefits, registered and taxable
  accounts, personal and corporate tax as CRA collects it, inter-corporate loans, drawdown, real estate, life insurance,
  family / alter ego / joint partner trusts, and deaths and estates (including spousal share rollovers and charitable
  bequests). Two plans (or a plan against a stress case or optimizer candidate) can be compared side by side
  (`POST /api/v1/projections/compare`), returning nominal and real deltas for lifetime totals, estate breakdown,
  government benefits, and aligned calendar years.
- **The optimizer** (`POST /api/v1/optimizations`): searches the plan's decisions (retirement, CPP and OAS start ages,
  drawdown order, pension splitting, corporate dividends, life insurance, estate freezes) for one or more goals,
  returning per-goal winners and a Pareto-optimal `goalComparison` table when multiple goals are selected, optionally
  constrained to plans that stay funded under chosen stress cases. Searches can be sized, followed, stopped, projected
  or compared (`/api/v1/optimizations/project`, `/api/v1/optimizations/compare`), and swept across assumption rates or
  tax-rule changes (`POST /api/v1/optimizations/sweeps`).
- **Stress cases** (`POST /api/v1/simulations/stress`): the plan through the presets (a crash, a lost decade, high
  inflation, stagflation, history from each year since 1928, a longer life or an early death, a tax rule change) or a
  request's own paths, lives and tax rule changes, each beside the plan's own outcome, plus single-run full projection
  (`POST /api/v1/simulations/stress/project`) and side-by-side comparison (`POST /api/v1/simulations/stress/compare`).
- **Corporate books** (`POST /api/v1/accounting/reconcile`, `/compliance`, `/gifi`, and `/api/v1/books` when enabled):
  standalone T2 return reconciliation against filed lines with `nextOpening` carry-forwards, statutory tax-filing and
  corporate-law minute-book compliance checklists, and GIFI Schedules 100 and 125 generation from cent-exact book
  balances.
- **Calculators**: each tax and benefit on its own endpoint, some with a page (personal tax, CPP, OAS, TFSA, FHSA, RESP,
  passive income, payroll). The full list and how each is verified: docs/model/README.md, How each calculator is
  verified; what each is checked against: docs/testing.md. Where the law leaves a choice to the taxpayer (an election),
  the calculator takes it as an input, or chooses it by a policy the request names (one set of names for every
  calculator: docs/model/conventions.md), the choice and its policy written in the response. Personal tax, corporate
  tax, HST, real property, shares at death, and estate income tax (T3) are the electing calculators: each takes every
  election it has as an input and chooses the ones left out.
- **The MCP server** (`/mcp`, stateless Streamable HTTP): every calculator and corporate accounting endpoint
  (`accounting-reconcile`, `accounting-compliance`, `accounting-gifi`) as a tool taking its endpoint's JSON (marginal
  rates and CPP statement parsing included), each field's form line or statute in its description, named by its
  endpoint's operationId (`personal-tax`); the plan tools `projections` (summary and warnings, plus requested `years` at
  ~60 KB each), `projections-compare` (side-by-side deltas), `simulations-stress` (each case's outcome), and
  `optimizations` (best plan plus up to 5 runners-up, stopping after 60 seconds); and `guide://`, `cfo://results/<tool>`
  (form line / statute for every response path), and `cfo://reference/*` (provinces, stress presets, locked-in
  jurisdictions) as resources.
- **The OpenAPI spec** (`/v3/api-docs`): every endpoint's request and response, generated live and not committed to git
  (docs/api.md, The OpenAPI spec).
- **The pages**: the `Plan` workspace (inputs, results year by year nominal and real, stress cases, the optimizer, and
  plan comparison), the `Books` workspace (`T2 Check & Balances`, `Filings`, `Minute Book`, and `GIFI Statements`, with
  `Carry opening to plan`), and the `Calculators` workspace with a page for each of the 8 standalone calculators; plans
  and books upload and download as JSON, and the guide (`src/main/resources/guide/`, a Markdown file a section, served
  at `/api/v1/guide` and as MCP resources) explains every input (of the calculators without a page too, for their
  tools).

What's left is in [docs/roadmap.md](docs/roadmap.md).

## Docs

- [AGENTS.md](AGENTS.md): the project, its scope and the rules every change follows, and which doc to read first for
  which work.
- [docs/code.md](docs/code.md): how the code is written.
- [docs/architecture.md](docs/architecture.md): the principles, high-level architecture diagrams, the packages, the
  rules between them and their main types.
- [docs/model/](docs/model/README.md): how Canadian tax and benefits are modelled, what isn't, and why.
- [docs/api.md](docs/api.md): how requests and responses are shaped and named.
- [docs/ui.md](docs/ui.md): the pages' rules and how they're built.
- [docs/testing.md](docs/testing.md): how the numbers are kept right: scenarios, reference models, what each calculator
  is checked against.
- [docs/roadmap.md](docs/roadmap.md): what's left, by calculator and part of the plan; what's next, in order.
- [docs/performance.md](docs/performance.md): how fast it runs, how that's measured, and what was tried and not kept.
- [src/main/resources/reference/README.md](src/main/resources/reference/README.md): the reference data (tax tables,
  rates, limits) and their sources.
- [src/main/resources/scope/README.md](src/main/resources/scope/README.md): the structured Scope exclusion files per
  calculator and for planning.
