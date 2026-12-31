# Roadmap

Work still to do. Next is in order; the sections below it aren't.

## Annual upkeep

Reference data, published examples, and form-line checks that wait on CRA, ESDC, Ontario, or Statistics Canada:

- 2027's quarterly and later-year updates still to come: `oas/2027.json` (Q2-Q4 2027 as ESDC announces each quarter),
  `tax/prescribed-rates.json` (Q2-Q4 2027 as CRA announces each quarter), and `tax/passenger-vehicles.json` (2027
  automobile limits once Finance Canada announces them).
- 2027's figures stored from their statutes before CRA, ESDC, or Ontario publishes the pages, checked against them when
  they're out: Ontario's sales tax credit, energy and property tax credit and Northern Ontario energy credit amounts
  from July 2027 (`benefits/credit/2027/on.json`: s. 23(3.3)'s chain × 1.021) and its seniors' income threshold for the
  2026 base year ($38,166); Ontario's child benefit from July 2027 (`benefits/child/2027/on.json`: $1,797 over $27,429);
  Ontario GAINS from July 2027 (`benefits/gis-supplement/2027/on.json`: $94/month); `oas/2027.json`'s Q1 2027 GIS
  amounts and cut-offs against ESDC's Table of Benefit Amounts; `registered/resp.json`'s 2027 CLB thresholds against
  ESDC's promoter notice; `cpp/2027.json`'s `actualBaseContributionShare` (82.6087%, 4.75 over 5.75) against 5000-S8
  (27); and 2027 Ontario TD1ON / TD1ON-WS / ON428 credits beyond T4127 (`tax/personal/2027/on.json`).
- Each month's Ontario CPI as Statistics Canada publishes it into `reference/payroll/payroll-tax/on.json`'s
  `consumerPriceIndex` (October 2027's in November 2027, ...), so the Employer Health Tax exemption from 2029 reads the
  published index as far as it goes (taken as published: Reg. 319, stored whole, prescribes no adjustment under s.
  2.1.1(4)(a)).
- `cpp/2026.json`'s `actualBaseContributionShare` (83.1933%, the 2025 Schedule 8's, 5000-S8 E (25) Part 3 line 9)
  checked against 5000-S8 (26) when CRA publishes it, and the form stored with the turn's sources.
- CRA's OAS recovery tax example is published only for 2025: codify its 2026 edition when it's out.
- The T1 guides' examples and 2026 ON428 primary-source figures (including Ontario's 2026 under-18 disability supplement
  `$6,121`, medical threshold `$2,940`, and attendant-care caps `medicalAttendantCareCap` /
  `medicalAttendantCareDeathCap` from `5006-PC` / `RC4065`, currently chained by s. 23) are published only for 2025:
  codify their 2026 editions (the 2026 ON428 and its worksheet, `5006-PC`, `RC4064`, `RC4065`, and `T1032` for 2026,
  early 2027). Split income (TOSI), a final return and a separated couple stay hand-checked.
- Form-local lines (T1 "76", ON428 "8" to "90", Schedule 500's letters, Schedule 9's "13" to "22", "F" and "G") move
  when CRA renumbers a form: check them with each year's forms.
- Budget 2026's proposed Build Canada Workers Benefit (`BCWB`, referenced in `tax/personal/2027/federal.json`): watch
  for enactment and update federal personal tax rules/reference data once in force.

## Backlog

Not needed by any plan yet.

- Other provinces ([other-provinces.md](designs/other-provinces.md)): each province's rules beyond Ontario's, what a
  person or a corporation reaching two provinces needs, and Quebec, a design of its own. A gap only a second province
  can settle is added to the design, not here.

- Foreign holdings and currencies ([foreign-currencies.md](designs/foreign-currencies.md)): USD alongside CAD via a
  `CurrencyAmount` wrapper keeping `Money` and the standalone calculators CAD-only, FX assumptions, CAD ACB and ITA s.
  39(2) on USD cash, US withholding by account type, T1135/US-situs warnings, and UI support.
