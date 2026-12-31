# API design standards

How every endpoint's request and response is shaped and named. New fields follow these rules from the start. The JSON
settings themselves are in `common.Json`.

## Shaped by the government's forms

Every request and response, the calculators' and the projection's alike, takes and gives amounts as the government that
administers them does (CRA for the T1, T2, T3 and their schedules, slips and the HST return; ESDC for CPP, OAS and GIS;
a province for its own, the Employer Health Tax's return, the estate information return), not as properties of our own:

- One field per form line, slip box or statement figure, named after it, its line in `@FormLine` (docs/code.md, Model).
  A line a form gives is written in the response, whether the page shows it or not: a return in the projection shows the
  lines it was worked out on (a T1's income by line, Schedule 3's gains), as the form does.
- What a form asks for is what the request asks for, and what the law asks that no form shows is a field of its own,
  named as the law has it (a date of death, the pay received in the CPP's pensionable months). Totals and roll-ups are
  results, never inputs.
- What happens after filing is shown as the government shows it: a reassessment as a change to the year it's of, a
  carry-back as the loss year's request that reassesses the earlier year, a refund taken back where the notice of
  reassessment takes it.
- The form gives the shape; the law gives the figures. Where a form departs from the statute, the line keeps the form's
  number and name, the engine works out what the law says, and docs/model/ says where they differ.
- Only what no form or statute has (a plan's accounts, strategies, goals, a comparison, a planning figure: `@Planner`)
  is shaped by these standards alone.

## Endpoints

- Stateless: the full input in, the full result out, nothing stored. `POST` with a JSON body; `GET` only for small
  lookups by query parameter (`/api/v1/personal/tax/marginal-rates`).
- Versioned and named after the packages: `/api/v1/projections`; an area's under its name (`/api/v1/personal/...`,
  `/api/v1/corporate/...`), shared ones top-level (`/api/v1/payroll`). Path segments are lowercase, hyphenated
  (`withdrawal-limits`).
- One endpoint per calculator, and a calculator takes what it computes from as input, never the plan. A person's age may
  come as a birth date instead (`birthDate`: the age reached in the year), as a plan has it. Beside it,
  `GET <its path>/years` lists the years it computes from published tables (`[{year, estimated, provinces}]`), and the
  current year, `estimated`, while some table it reads has no file for it. Each year's `provinces` are those whose rules
  it has, from the tables it reads (`[{province, estimated}]`: estimated when one of the province's stands in for the
  year; none for a calculator that reads no province's), and `defaultProvince` is where a request that names none is
  taken to be: what a page shows before a result says otherwise. Supporting lookup endpoints (the full list is in
  `/v3/api-docs` and `src/main/resources/api/commands.tsv`) follow the same `GET` pattern: plan provinces
  (`/api/v1/projections/provinces`), locked-in jurisdictions, OAS social security agreements, display names for API
  codes (`/api/v1/names`: `provinces`, `jurisdictions`, `lockedInJurisdictions`, `salesTaxes`, `forms`, `acts`), plan
  top-ups and band choices, and `/api/v1/reference/tables`.
- A projection, a search, a stress test or a calculator reports what produced it: `engine: {version, tables}`, each
  reference table it read (a search or stress test: any of its runs) as
  `{type, jurisdiction, year, status, estimatedFrom}` (codes the page names, never file paths; no year for a file
  without one, such as `registered/tfsa.json`; `estimatedFrom` the first year that read it having no file of its own,
  its amounts carried there, left out when none: every such year is after its own, as no year before a calculator's
  first table is taken). `GET /api/v1/reference/tables` lists every published year of each year table in the same shape.
  `?explain=true` adds each year's trace; it never changes the numbers.

## Shared types

- One type per concept, used by every endpoint that reports it: the calculator's own (or `common`'s), embedded whole in
  the projection rather than restated field by field. A corporation's year holds the corporate calculator's
  `CorporateTax`; a person's year holds `PersonalTax`; payroll deductions, CPP, OAS and GIS amounts, dividends by type
  and net worth are each one type.
- Requests may differ where the inputs differ (the tax calculator takes a year's amounts, the projection derives them
  from the plan), but a concept both take (an investment's yields, a corporation's opening balances, dividends by type)
  is one type.
- People and corporations share a type where the bookkeeping is the same (accounts, investments, opening balances from
  the last return), each with its own tax fields.

## Values

- Amounts are `Money`: CAD, bare numbers at the cent, written plain (no exponent, no trailing zeros); a zero is written.
  Where the engine rounds: docs/model/conventions.md, A form's precision.
- Rates are `Rate`: decimals (`0.025`, not 2.5). Factors are `Factor` (an inflation index, the CPP adjustment): bare
  numbers (`1.42`). Responses write both to 6 decimals (half up), plain, without trailing zeros; a zero is written.
  Request fields that can carry a ratio computed by the engine (shares, weights, and `InflationIndexRequest`'s rates)
  write all 16 decimals kept by `Rate` (`Rate.Exact`), plain, without trailing zeros, so calculator requests round-trip
  through JSON unchanged; a factor the engine computed that a request carries (a CPP pension's adjustment factor after a
  division) is written whole the same way (`Factor.Exact`), in the request and where a response gives it for one.
- A rate's name ends in `Rate` (`inflationRate`), a share's in `Share` (`ownerShare`, `payoutShare`), a factor's in
  `Factor` (`inflationFactor`); an amount has no suffix.
- An index a calculator follows as the projection passes it (the CPP and OAS estimates' `prices`, the CPP's `wages`) is
  `{"base": 2026, "rate": 0.025, "rates": {"2027": 0.031}}`: its base year, each year's growth over the one before where
  `rates` names it (a simulation's path), else `rate`; left out, the request's `inflationRate` stands in, from its year.
  It's read as `InflationIndexRequest`: `rate` in `inflationRate`'s range, a year's rate above -100% (a path's can pass
  the range), a field it doesn't have reported on its own path (`prices.growth`).
- A request amount is in `startDate` dollars and is annual, unless it sits beside a `frequency`: then it's one payment
  (an expense's, an income's, a class dividend's).
- Dates are ISO `yyyy-MM-dd`; a month (a pension's first payment, a schedule's month, a break-even's) is `yyyy-MM`, and
  a day of every year (a corporation's year end) `--MM-dd`, in requests and responses alike. A `...Date` field
  (`birthDate`, `retirementDate`) is a fixed date. A field that may follow the plan's calendar is a `PlanDate`, named by
  a bare verb for what happens (`starts`, `ends`, `closes`): a date (`{"_type": "DATE", "date": ...}`) or an event the
  calendar dates (`{"_type": "RETIREMENT", "personId": ...}`), never a date field beside an event field. Years are bare
  numbers (strings as map keys). Ages and counts are integers, asked for only where the rule is an age (a CPP start
  age), never in place of a date the plan knows. A time limit gives two days: its `dueDate`, the day the Act names, and
  its `paymentDate`, the day a holiday runs it to (Interpretation Act s. 26, a province's own rule); an instalment or
  remittance has them beside its amount, a return's or balance's day is the pair alone (`common.DueDay`:
  `payments.balanceDue`, `returnDue`, an estate's `probate.provincial.returnDue`, a trust year's `balanceDueDay`).
- An amount given in startDate dollars that changes from year to year says how in a `growth`: `{"_type": "NONE"}` (the
  same nominal amount), `{"_type": "INFLATION"}` (the plan's), `{"_type": "WAGES"}` (the plan's wage growth),
  `{"_type": "SHELTER"}` (the shelter rate), or `{"_type": "RATE", "rate": ...}` (its own), never a flag
  (`inflationIndexed`) beside a rate. Left out, each item's default (the normalizer's): inflation for what's spent, none
  for what's earned.
- An amount a plan pays on a schedule that a rule can work out is a `PlanAmount`: a fixed amount with its growth
  (`{"_type": "FIXED", "value": ..., "growth": ...}`) or a rule (`{"_type": "TFSA_DOLLAR_LIMIT"}`), named by CRA's term
  where it has one, never a flag beside an amount (`tfsaLimit`). Each field names the types it takes
  (`@AllowedAmountTypes`; another is `<path>._type` "is not allowed here"). Incomes (a salary's `YMPE`, `YAMPE`,
  `MOST_RRSP_ROOM`), expenses (`FIXED`, or `BALANCE` to spend all the source account can give on each payment date),
  transfers (`TFSA_DOLLAR_LIMIT`; `TFSA_ROOM`, `RRSP_ROOM`, `RRSP_NEW_ROOM`, `BALANCE`, `RRIF_MINIMUM`, `LIF_MINIMUM`
  and `LIF_MAXIMUM`, worked out on the day), realized gains (`UNREALIZED_GAINS`: all of it), a corporation's business
  income, running costs and class dividends, and an income target's floor and ceiling (`OAS_RECOVERY_THRESHOLD`,
  `FEDERAL_BRACKET` or `PROVINCIAL_BRACKET` with its `bracket`) take one. `GET /api/v1/plan-amounts` lists the types
  (label, help) and each field's. Responses carry only the amounts paid.
- Ids are bare strings, one kind per field. A reference is named `...Id` (`ownerId`, `payerId`); a list of them `...Ids`
  (`accountIds`). A field that may name more than one kind (`holderId`) is resolved against the plan.
- Enums are `UPPER_SNAKE` codes. The discriminator of a polymorphic type, request or response, is `_type`
  (`"_type": "RRSP"`), so it never clashes with a variant's own field; any other field naming a kind is `type` (a
  dividend's `"type": "ELIGIBLE"`).

## Requests

- A plan may have a `name`, a title the page shows; the engine doesn't use it.
- Unknown fields are rejected. Fields a user may leave out are left out (not null, not zero), and the engine resolves
  them to their defaults before validating. A written `null` is a field left out (the mapper skips it: a preset default
  stands, a field with none stays empty); reference files, read strictly, keep theirs.
- Validation is reported together, never the first error alone (see Errors).
- A map whose order means something (a holding's `parts`, the order a cent's tie falls to) is read in the order its keys
  are written, as a JSON object keeps them; the help page says so where it matters, and nothing else reads a map's
  order.
- Written as responses are (see Responses), so a request a response carries (the projection's calculator requests) reads
  back as written: a zero is a zero and a field left out is none.

## Responses

- Every amount is written, a zero too, and booleans and counts; left out are nulls and empty lists, maps and strings (a
  map's entries too). A record with nothing in it is still written (`{}`). The page reads a missing field as null or
  empty. `ConventionRulesTest` keeps it so: no serializer's `isEmpty`, no `@JsonInclude`, only `common.Json` sets the
  inclusion.

- Nominal and real: an amount the page can show in real dollars comes as both, `nominal` and `real` (`startDate`
  dollars, derived by deflating), never as parallel fields (`x` beside `xReal`):

  - a row: `{nominal: {type, name, ..., amounts}, real: {type, name, ..., amounts}}`, each side the whole row (what
    deflating leaves alone, such as kinds, names, flags and rates, is the same in both);
  - a map of plain amounts: one pair of maps, `{nominal: {id: amount}, real: {id: amount}}`, never a pair per number.

  Amounts of a single calculation year (the tax, corporate tax, payroll and HST calculators) are nominal only.

- A projection is `engine` and `warnings` (about the run, its inputs as well as its outcome), its `summary` (the plan's
  outcome as a whole: its dates, `milestones`, `totals`, `events`, `estates`, `freezes`) and its `years`. A caller asks
  for fewer years with `?years=` (`all`, the default; `none`; a year, `2040`; or a range, `2040-2045`): the run is the
  same, only the years written change, so the summary is always the whole plan's.

- A projection year is grouped by owner: its summary at the top (`nominal` and `real` totals, `netWorth`, flags such as
  `funded`), the household's parts under `household` (incomes, spending, accounts, taxes, property), each corporation's
  year under `corporations`, and each trust's under `trusts`.

- Entities are maps keyed by id (`accounts`, `corporations`, `trusts`, `people`, `employees`), each value without its
  id; lists are for what has an order (years, milestones, payment dates). A set (`engine.tables`, `errors`) is a list in
  no particular order: the page orders what it shows, and the tests and dumps compare it in any order. Nothing is
  matched to the request by position.

- What an amount means is decided once, in the API, as a flag (`funded`, `partial`, `overLimit`, `instalmentsDue`,
  `saves`); docs/ui.md has the rest (no math in the page).

- No display text, except error and warning messages: no labels (budget items without a group are `ungrouped`, beside
  the `groups`, not a key named "Ungrouped"), no sentences in data fields, no amounts formatted into messages.

- Breakdowns hold their parts and their `total` (`{capital, eligible, nonEligible, total}`); a sum is reported once, not
  again as a sibling field.

## The OpenAPI spec

The API is described by a live OpenAPI 3.1 spec served at `/v3/api-docs` (no Swagger UI, not committed to git;
`OpenApiSpecTest` checks its structure and keeps `src/main/resources/api/commands.tsv` in sync with
`-Dopenapi.update=true`). Its `version` is `v1`, the server is `/`, and its `description` carries the API conventions
(`financial.api-conventions`). How `app.openapi` generates it and how MCP tools read it: docs/architecture.md, `app`.
Contract rules every endpoint and field follows:

- **Operation IDs & tags**: an operation is named by its path after `/api/v1/`, segments joined by `-`, path variables
  left out (`/api/v1/corporate/tax/years` is `corporate-tax-years`); where two operations would share a name, each takes
  its HTTP method after it (`plans-get`, `plans-put`, `plans-delete`), and a collection `GET` beside an item `GET` takes
  `-list` (`plans-list`). Nothing is written on a controller for it. Each operation is tagged with its area (its
  controller's package; `common`'s by vertical, `reference`). The MCP tools and the command line use the same names.
- **Summaries, descriptions, and responses**: every controller method carries `@Operation(summary, description)`
  (`OpenApiSpecTest` checks both): the summary a few words in sentence case with no full stop ("Marginal tax rates"),
  the description what it answers and what left-out inputs default to. Answers are `application/json`; any operation
  taking a body or query declares a 400 `Problem` (`application/problem+json`) with `ValidationError` items, and other
  statuses are declared with `@ApiResponse` (e.g., 404, 204).
- **Schema naming & polymorphism**: a schema is named by its class (nested classes prefixed by enclosing classes;
  generic types by class and type arguments joined with `_`, e.g. `NominalAndReal_Map_AccountId_Money`), and a field
  with `@JsonIgnoreProperties` gets its own schema (`CorporateTax_without_...`). Two types sharing a simple name fail
  the spec — rename one. Polymorphic bases are `oneOf` of their subtypes' `$ref`s with a `discriminator` on `_type`, and
  each subtype is a standalone object with `_type` as a required `const` (no `allOf`).
- **Properties, nullability, and formats**: request and response share one schema per type from Jackson's introspection
  (including `@JsonProperty` computed getters and `@JsonUnwrapped`). Builder-only inputs are `writeOnly: true`;
  getter-only outputs on a builder type are `readOnly: true`. `required` covers fields validation holds non-null without
  a `@Builder.Default` (or collections/maps requiring at least one element). `Money` is a `number` with
  `multipleOf: 0.01` and `format: money` (`WorkingMoney` is never serialized), `Rate` is `format: rate`, `Factor` is
  `format: factor`, `Year` is an integer (`^[0-9]{4}$` as a map key), and `YearMonth` is `yyyy-MM`.
- **Sources & descriptions**: every request-side amount, rate, or factor carries a source annotation (`@FormLine`,
  `@Statute`, `@Given`, in the order docs/code.md, Model gives), exposed in the spec as `x-sources` (`AmountSource`
  variants: `FORM_LINE`, `STATUTE`, `EACH_JURISDICTIONS_FORM_LINE`, `EACH_JURISDICTIONS_STATUTE`, `NAMED_BY`, `PLANNER`,
  `GIVEN`; `GET /api/v1/sources/{operationId}` exposes an operation's paths). Shared notional-account records inherit
  sources from the field holding them. A property's description combines what the code says (form line, statute, or what
  an id references) with the guide's `## Fields` item (`app.guide`, docs/ui.md, Help), separated by a full stop.
  `OpenApiSpecTest` verifies every `## Fields` key matches a spec property, every non-container request value property
  has a description (`target/fields-missing.txt`), and every request amount/rate/factor has `x-sources`
  (`target/amounts-unclassified.txt`).

## Names

The forms name what they show (Shaped by the government's forms); what no form names takes one name per idea across
every endpoint, in CRA's and ESDC's terms where they have one. The names themselves are in the OpenAPI spec.

- Plurals for a year's flows (`deposits`, `withdrawals`, `dividendsPaid`); no `total` prefix but where a form has one
  (`totalIncome`, T1 line 15000; a year's income received is `income`).
- `federal` and `provincial`, never a province's name; `province` is residence, `jurisdiction` who sets a rule
  (`FEDERAL` or a province), postal codes (`ON`).
- What carries in from the last return: a person's and a corporation's `opening` (room, pools, prior-year income); in
  the personal tax request, which has no `opening`, a field of the taxpayer named for its line, or the law's term where
  no form shows it, with `LastYear` (`splitPensionDeductionLastYear`, line 21000), the year before's `YearBefore`. A
  figure from last year's return stands in place of last year's result (`opening.taxableCapital`, line 690), never
  beside it.
- A balance kept over the year is `{opening, additions, reductions, closing}` (the notional accounts) or, for an
  account, `{opening, deposits, withdrawals, growth, closing}`; what only a person's account has is in its `personal`
  part.

## Policy names

How a calculator chooses an election the request leaves out is a policy, named by what it does; the name is the
response's `policy` and one enum per election in the calculator's `…Policy` holds it (`PensionSplitting`'s subtypes for
the pension split). One convention for all:

- **Objectives**, a figure made least or most: `LEAST_TAX`, `MOST_TO_HEIRS` (the estate's `toHeirs` with what the
  family's other holdings gain or lose), `MOST_TO_ESTATE` (its `toHeirs` alone), `MOST_TO_HOLDERS`. Plural parties take
  no article; one word per objective, never `OPTIMAL`. The figure, its tie rule and any band the search allows are in
  the election's own file in docs/model/; a band is the search's tolerance, not another objective.
- **Stated rules**, named by what they set: a yes or no, `ELECTED` and `NOT_ELECTED`; an amount, `IN_FULL`,
  `UP_TO_THE_<limit>`, `MOST_THE_<figure>_CAN_USE`, `SHARE_OF_THE_<figure>`; a priority, `<what>_FIRST`; an order of
  several keys, `<whose>_ORDER`; one of the law's options, its name, with a condition after `_WHERE_`; another
  election's value, `AS_THE_<election>`. The law's own names are the exception, each listed with its provision in
  `ConventionRulesTest` (`FIRST_INSTALMENT_BASE`: ITA s. 157(1)(a)(ii) and (1.1)(a)(ii)).
- Every election has its field in the calculator's `…Policy`, one with a single policy too (corporate tax's
  `lossesToPrecedingYear`), named as the election and left out its default; `ConventionRulesTest` checks that every enum
  nested in a `…Policy` class is the type of one of its fields.
- No `CURRENT`, no `OPTIMAL`, no string constants standing for a policy; `ConventionRulesTest` checks every constant of
  every calculator's `…Policy` enum, and the pension split's names, are an objective or follow this grammar.

## Errors and warnings

- An amount typed on a form's line is taken as the form has it written: to the cent or, on a form filed in dollars, to
  the nearest dollar, half up (the finer where a field is on lines of both; a guide's working figures as typed). That is
  a figure carried from a filed return or typed from a form (an opening balance from last year's return, a slip's box, a
  claim or election the filer writes). What happened (an amount paid or received, a transaction, a book balance) is
  taken at the cent whatever the form that reports it has: the books stay exact to the cent, only the return's lines are
  in dollars (the owner's choice); its `@FormLine` has `CENTS`, a comment beside it naming the form's dollars. It holds
  for the API, the MCP tools and plan files alike. Each amount it moves is a warning on the response,
  `AMOUNT_TAKEN_AT_FORM_PRECISION`, with the request's `path`, the value `typed` and the value `taken` (plain decimals,
  so a cent's fraction shows) and no `year`; every response has `warnings` (`common.Warned`, which `ConventionRulesTest`
  checks of each posted response).

- Every 400 is a `ProblemDetail` with `errors: [{field, message}]`, one per violation, the field a path into the request
  (`accounts[1].ownerId`). A missing type is `<path>._type` "must not be null", an unknown one "is not a recognized
  type", a field of another subtype "not a recognized field", an unknown enum code "is not a recognized value", any
  other value of the wrong kind "is not a valid value" (never the parser's own message, which quotes the input). A run
  made in parallel (a search's, a stress case's) that finds the request invalid is a 400 too, and so is a search named
  by an id already running (`searchId` "is already running"). User input is never part of a message template
  (docs/code.md, Model).

- `warnings` flag what's worth a look but isn't an error: each has a stable `code`, its `year` (none on a warning about
  the request), what it's `about` (ids of any kind), at most one `amount` (in a projection, in the row's nominal/real
  pair; a second amount is a second warning), and a `message` without amounts (`common.Warning`).
