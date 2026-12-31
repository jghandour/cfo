# Foreign holdings and currencies

What supporting currencies beyond CAD (starting with USD) would take in the projection, accounting, and UI. Not started:
everything in the engine is CAD today, and the Backlog entry in `docs/roadmap.md` links here.

## Today

Every amount in the engine is `common.Money`, whole cents on a `long` serialized as a bare JSON number, always CAD. The
standalone calculators already model the CAD side of foreign income: `Yields` carries `foreignIncomeRate` and
`foreignTaxRate` (T5 boxes 15 and 16), the personal, corporate, and estate tax calculators compute the foreign tax
credit (T2209, ON428, T2 Schedule 21, T3) and s. 20(11)/(12) deductions, and `accounting.compliance` already checks Form
T1135 (`specifiedForeignPropertyCost` over $100,000) for standalone corporate filings.

## Currency representation

Keep `Money`, `WorkingMoney`, `UnitPrice`, and all standalone Canadian tax, payroll, benefit, HST, probate, and land
transfer tax calculators pure CAD: by law Canadian returns and forms are reported in CAD (ITA s. 261(2)), and keeping
`Money` a single `long` avoids runtime currency checks across hot loops and avoids churning 25+ CAD-only endpoints and
scenarios.

Where foreign currency actually exists (accounts, holdings, household incomes and expenses, business revenue and running
costs, transfers, and native-currency response figures), introduce a wrapper type — `CurrencyAmount(Money amount,
Currency currency)` with `Currency` starting at `CAD` and `USD` — rather than adding `Currency` to `Money` or carrying
an unattached sibling `currency` field:

- **Compile-time boundary:** CAD-only calculators, form lines, and `Money` arithmetic will not accept a
  `CurrencyAmount`; callers must convert explicitly (`toCad(fxRate)` -> `Money`) before amounts enter tax or benefit
  math or CAD totals.
- **Per-currency balances on accounts:** Model cash per currency (`Map<Currency, Money>` or per-currency `CASH`
  holdings) rather than forcing a single currency per account. Real Canadian brokerages routinely hold CAD and USD cash
  and securities inside a single RRSP, TFSA, non-registered, or corporate account, and CRA tracks registered limits per
  account in CAD.
- **Zero-balance holdings:** A zero `CurrencyAmount` (`{"amount": 0, "currency": "USD"}`) still carries its currency, so
  empty USD holdings need no separate currency field.
- **Tax-basis fields stay CAD:** `adjustedCostBase` and s. 112(3) prior-dividend stop-loss fields on `Investment` stay
  plain CAD `Money`, enforcing ITA s. 261(2) in the type system.
- **Currency consistency validation:** Custom Bean Validation rules enforce that related `CurrencyAmount` fields on the
  same item agree in currency (for example, a debt's principal and payment, or an item's amount and caps).
- **JSON shape:** Optionally accept a bare JSON number as `CAD` in `CurrencyAmount`'s deserializer if backwards
  compatibility with existing plan JSON is wanted; otherwise require the object shape on wrapped fields only.

## FX assumptions, conversion, and real vs. nominal

- **`Assumptions`:** Add FX assumptions per foreign currency — a starting spot rate (e.g. USD to CAD) plus optional
  annual drift, or a rate path shaped like `InflationIndexRequest` (`base`, `rate`, per-year `rates`) so stress tests
  and Monte Carlo (`planning.stress`) can drive FX shocks and paths cleanly.
- **Cross-currency funding:** When a CAD outflow draws from a USD account (or a USD outflow draws from a CAD account),
  convert at that date's FX rate, optionally applying a conversion spread/fee (e.g. bank FX spread vs. Norbert's
  Gambit).
- **Nominal and real (`Deflatable`):** Engine totals, flows, and net worth stay in CAD and deflate by Canadian CPI as
  today. Native USD balances reported alongside CAD on USD accounts or holdings stay nominal USD (clearly separated from
  CAD `nominal`/`real` pairs) so Canadian CPI is not misapplied to USD figures.

## Canadian tax law rules

- **CAD reporting (ITA s. 261(2)):** Tax results are always computed in CAD at the transaction date's FX rate (ITA s.
  261(3) functional-currency elections for corporations are out of scope unless a plan needs them; they do not apply to
  individuals, trusts, payroll, or GST/HST).
- **Capital gains and ACB (ITA ss. 39(1), 47(1), 261(2)):** Gains cannot be computed in USD and converted at sale. Every
  purchase, reinvested distribution (DRIP), and return of capital (ROC) updates CAD ACB at that event date's FX rate,
  and every sale converts proceeds at the sale date's FX rate. Pure FX movement therefore produces CAD capital gains or
  losses, which also feed superficial and suspended loss rules (ss. 40(2)(g)(i), 54) and identical-property averaging
  (s. 47(1)).
- **Foreign currency cash (ITA s. 39(2)):** Unlike CAD `Investment.Type.CASH` (no capital gain or loss), USD cash is
  capital property (or on income account when held in an active business). Converting USD to CAD, spending USD cash, or
  buying a USD security with USD cash disposes of USD cash against its CAD ACB. Individuals receive an annual $200
  exemption on net FX capital gains or losses under s. 39(2) (only the excess over $200 is reported); corporations and
  trusts do not.
- **US dividend withholding and asset location (Canada–US Tax Treaty Art. X, XXI):** Currency is distinct from security
  domicile (a CAD-traded ETF can hold US equities; a USD-traded ETF can hold non-US equities). Directly held
  US-domiciled equities and ETFs face 0% US withholding in an RRSP/RRIF/LIRA/LIF (treaty-exempt), 15% irrecoverable
  withholding in a TFSA/FHSA/RESP, and 15% recoverable withholding (via FTC) in non-registered, corporate, and trust
  accounts; withholding inside a Canadian-domiciled ETF holding US shares is lost in registered accounts. Modelling
  domicile and withholding by account type makes asset location a real optimizer lever.
- **Registered room and limits:** RRSP, TFSA, FHSA, and RESP contribution room and over-contribution penalties remain in
  CAD, measured at the contribution date's FX rate for USD cash or in-kind contributions.
- **Reporting and estate warnings:**
  - **Form T1135 (ITA s. 233.3):** Emit a warning for individuals, corporations, and trusts whenever the aggregate CAD
    cost amount (ACB, not FMV) of specified foreign property exceeds $100,000 at any time in the year (excluding
    registered accounts, Canadian-domiciled funds, and active-business-use property).
  - **US estate tax (Canada–US Treaty Art. XXIX-B):** Emit a warning at death when directly held US-situs assets (US
    stocks/ETFs, US real estate — not USD cash at a Canadian bank or Canadian-domiciled funds) and worldwide estate
    cross the treaty/US exemption thresholds.

## Scope across the plan and accounting

- **Personal, corporate, and trust parity:** Accounts, holdings, cash, and distributions work identically across
  individuals, corporations, and trusts (per `AGENTS.md`).
- **Household cash flows:** USD incomes (US salary, RSUs, US Social Security) and USD expenses (travel, snowbird
  spending).
- **Businesses (CCPCs and sole proprietorships):** USD-billed revenue (exported services to US clients are typically
  zero-rated for HST under ETA Schedule VI Part V, retaining full ITCs) and USD running costs (typically no Canadian
  HST). Corporate books (`accounting`) remain CAD for GIFI Schedules 100 and 125; if USD book balances are ever added to
  `accounting`, year-end revaluation of USD monetary assets/liabilities produces book FX gain/loss on Schedule 125 that
  reconciles on Schedule 1 until realized for tax.
- **US real property and debt:** Deferred unless needed (USD purchase/sale/mortgage/rent would also raise US income tax
  and FIRPTA questions).
- **Stays CAD-only:** All standalone Canadian government calculators and forms (T1, T2, T3, T4, T5, payroll, CPP, OAS,
  GIS, child and sales tax benefits, HST, probate, and land transfer tax).

## UI

- Currency selector on inputs that accept `CurrencyAmount` (accounts, holdings, incomes, expenses, business items).
- FX rate and drift controls in Plan Assumptions.
- Native USD balance shown alongside CAD on USD accounts and holdings, while plan totals and charts remain CAD.

## Staging (when started)

1. **Wrapper prep slice (CAD-only):** Introduce `Currency` and `CurrencyAmount` (validating `CAD` only) on the target
   request/response fields, verified with `tools/dumps/compare.sh` to keep all projection results identical.
2. **FX assumptions and USD accounts/investments:** Enable `USD`, FX rate paths, CAD ACB tracking, growth/sales/
   distributions, cross-currency funding, and ITA s. 39(2) on USD cash across people, corporations, and trusts.
3. **USD cash flows, businesses, warnings, and UI:** USD incomes, expenses, business revenue/costs, T1135 and US-situs
   warnings, and frontend currency inputs/displays.
4. **Asset location and FX stress:** Security domicile + treaty withholding by account type for the optimizer, and FX
   paths in `planning.stress`.
