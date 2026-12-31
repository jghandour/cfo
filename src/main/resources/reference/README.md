# Reference data

Rates, thresholds and tables the engine uses, kept as data so each year (and each province) can be added without code
changes. The `common.reference.ReferenceData` bean reads them; each vertical's `*BeanConfig` passes the parsed tables to
its calculators. Files with a `<year>` in their path are found by pattern, so a new year is new files.

## Layout

```
benefits/child/<year>/<jurisdiction>.json Canada child benefit (and child disability benefit), Ontario child benefit
benefits/credit/<year>/<jurisdiction>.json Canada Groceries and Essentials Benefit (GST/HST credit), Ontario sales tax credit
benefits/gis-supplement/<year>/<jurisdiction>.json the province's top-up to the GIS: Ontario GAINS (the benefit year from that July)
benefits/gis-supplement/on-consumer-price-index.json Ontario's monthly CPI (Statistics Canada v41691919), which GAINS's maximum follows after the latest year
benefits/payment-dates/<jurisdiction>.json federal: CPP/OAS/GIS, child benefit and groceries benefit dates; on: Ontario trillium benefit
cpp/<year>.json                           YMPE, YAMPE, contribution rates for the year
cpp/retirement-pension.json               CPP retirement pension start-age adjustments and maximums
cpp/ympe-history.json                     YMPE and YAMPE by year
ei/<year>.json                            EI maximum insurable earnings and employee premium rate
oas/<year>.json                           OAS maximum, deferral, 75+ increase, residency rules
oas/agreements.json                       social security agreements whose OAS terms are read (OAS Act s. 40): country, in force, credit, minimum Canadian residence
holidays/federal.json                     the Interpretation Act's holidays (s. 35(1)), past which a due date runs (s. 26)
holidays/<province>.json                  a province's holidays, past which its own time limits run (Ontario: Legislation Act, 2006 s. 88, 89(1))
payroll/non-periodic/<jurisdiction>.json  tax on a bonus or other non-periodic payment: each jurisdiction's part of the low-income flat rate
payroll/remuneration-ranges/federal.json  the Income Tax Regulations' Schedule I: each pay period's ranges of remuneration and the personal credits' mid-points (s. 102)
payroll/payroll-tax/<jurisdiction>.json   the province's tax on payroll: Ontario Employer Health Tax rates, exemption and instalment threshold
payroll/remittances.json                  payroll remitter types by average monthly withholding, and due dates
planning/guidelines.json                  FP Canada/IFP projection assumption guidelines: wage growth and shelter over inflation
planning/stress-cases.json                the fixed stress cases' figures: a crash, a lost decade, high inflation, longevity, an early death
planning/market-history.json              Canadian CPI and US stock total returns by year since 1928, the HISTORICAL stress case's paths
registered/lif/<year>/<jurisdiction>.json LIF maximum's C/F: the November CANSIM V122487 yield and the law's rates for F
registered/locked-in/<jurisdiction>.json  LIRA/LIF rules (unlocking, earliest age)
registered/rrif-minimum-rates.json        RRIF/LIF minimum rates (CRA's prescribed factors; not year-specific since 2015)
registered/rrsp.json                      RRSP dollar limits, money purchase limits and the wage measure (Statistics Canada v79311153) for the months the last one's product needs, deduction rules, federal withholding, HBP/LLP
registered/withholding/<jurisdiction>.json a province's part of the withholding on an RRSP or RRIF lump sum
registered/tfsa.json                      TFSA annual limits (2009+) and rules
registered/fhsa.json                      FHSA annual limits (2023+), carry-forward, lifetime limit, ages, participation years and the tax on an excess
registered/resp.json                      RESP rules (lifetime limit, CESG rates and maximums, ages, the EAP limits by date) and the CLB's thresholds and formula by year
tax/corporate/<year>/<jurisdiction>.json  federal.json, on.json
tax/corporate/payments/<jurisdiction>.json corporate tax instalments (monthly or quarterly), interest/penalty rates, balance-due day, and T2/T1135/T5/T2057 filing rules; a province's, its own instalment threshold
tax/attribution/federal.json              federal rules for the corporate attribution rule: specified shareholder 10%, specified individual age 17, designated person under 18 (ITA ss. 74.4, 74.5(5)(b), 120.4(1), 248(1))
tax/capital/federal.json                  federal rules for capital property: the trust stop-loss rule's share (s. 112(3.2), (3.3)), small-holding threshold (s. 112(3.01)), superficial-loss period (ss. 54, 40(3.4)) and the day from which a graduated rate estate's first three taxation years count
tax/estate/federal.json                   federal rules for an estate: a graduated rate estate's 36 months, trusts' 1972 start, alter ego and joint trusts' start and the settlor's age, a principal residence's first year, the personal-use floor, the cost above which a rental building is a class of its own, s. 146(1.1)'s preceding-year figures
tax/estate/on.json                        Ontario estate administration tax (probate): exemption, rate, rounding
tax/hst/on.json                           Ontario HST rate and quick-method rates, credit and eligibility
tax/hst/reporting.json                    GST/HST reporting periods by sales, return due dates, annual filers' instalments
tax/losses.json                           statutory transitional years for net capital and non-capital loss carry-forwards (ITA ss. 38, 111(1)(a), 111(8))
tax/personal/<year>/<jurisdiction>.json   federal.json, on.json (other provinces later)
tax/personal/payments.json                balance-due date and instalment threshold and dates
tax/tosi/federal.json                     federal rules for the tax on split income: s. 120.4's ages, hours, years and shares
tax/passenger-vehicles.json               passenger vehicles' capital cost limits (Reg. 7307(1)(b), (1.1)) by acquisition date: the HST credit's limit
tax/prescribed-rates.json                 the prescribed rate of interest (Reg. 4301(c)) by quarter from 2006 (the earliest CRA publishes): direct spousal loans (s. 74.5(2)), trust loans, the corporate attribution rule, a specified class's dividend cap (s. 256(1.1)(d)), and (with Reg. 4301(a)'s +4%) corporate instalment interest (s. 161(2))
tax/realty/federal.json                   federal real-property rules (principal residence, flip rule, rental building CCA class)
tax/realty/ltt-on.json                    Ontario land transfer tax brackets, residential surtax and first-time home buyer refund
```

Jurisdiction codes: `federal`/`FED`, and the CRA two-letter province codes (`on`, `bc`, ...).

## Conventions

- Rates are decimals (`0.0505` = 5.05%); a fraction the Act gives as one (38 1/3%) is
  `{"numerator": 23, "denominator": 60}`, worked exactly. Amounts are CAD for that year (nominal).
- Brackets: `from` is the bottom of the bracket; the rate applies to income above it up to the next `from`.
- Whether amounts are indexed for later years is written out: `"indexed": false` on Ontario's $150,000 and $220,000
  thresholds and the health premium, `pensionIncomeMaxIndexed: false` on the federal pension amount, `true` elsewhere. A
  file's `indexing` says how, as its statute does: the year's ratio to `ratioDecimals` (`null`: unrounded), each year
  from last year's amounts before rounding, rounded to a multiple of `roundTo` (`HALF_UP`: the nearest; `DOWN`: the one
  below). The chain starts from the published amounts, or from those they were rounded from where the file gives them
  (`unrounded`, in `benefits/child`, `benefits/credit`, `tax/personal` and `registered/resp.json`: checked at startup
  via `IndexedByYear.requireRoundsToPublished` to round to the published ones). The `unrounded` block holds only
  amounts, each at the same path as the published one it was rounded from (`credits.age.amount`, `brackets[1].from`);
  amounts omitted from `unrounded` start from their published figures, and a figure no indexed amount of the table is
  fails at startup.
- Values that change mid-year are lists of `{ "from": "<date>", ... }` (e.g. Ontario's small business rate).
- Each file is one Java class (a `ReferenceFile`) and is read strictly: a field the class doesn't have fails at startup,
  so a misspelt name can't silently become an empty value, and so does a field the file leaves out (a missing number
  would read as 0). What has no value is written out: `null` where the class allows one (a top tier's `upTo`,
  `ratioDecimals`, Ontario's donations `highIncomeRate`), `[]` for no entries, `0` for an amount that doesn't apply
  (Ontario's `canadaEmployment`).
- A shape that varies by rule, not by jurisdiction, has a `_type`: a credit's base amount is `FLAT` (`amount`) or
  `PHASED_OUT` (`max`, `min`, `phasedOutOverBracket`: from that bracket's start to the next's, numbered from 1).
- `notes` is one object at the top of the file, keyed by what each note is about: `general` for the file, a field's path
  (`rules.homeBuyersPlan`, `credits.donations.note`) for that field. Published values the engine doesn't use (yet) go
  there too, under their path, so they stay with their source.
- A source that is a statute or regulation (Justice Laws, e-Laws, a bill) names the provisions its values come from, and
  `src/test/resources/citations.json`'s `references` lists them, each with its operative words read at the source
  (`CitationsTest` requires it; `node tools/citations/download.mjs` checks the words are still there).
- Every file has `sources` (name, URL, retrieved date) and a `status`:
  - `verified`: taken from the cited primary source and cross-checked.
  - `partial`: some values incomplete or flagged `VERIFY` in `notes`.
  - `conflict`: sources disagree; the chosen value and the disagreement are in `notes`.

## How values were gathered

Primary sources are CRA (rates pages, T4127 payroll formulas, indexation table, prescribed RRIF factors), OSFI, FSRA and
provincial budgets. Pages were downloaded and their text extracted directly; no values were taken from summaries.
TaxTips.ca was used as a cross-check (and for credit amounts that CRA spreads across many forms); where it disagreed
with CRA, CRA was used and the difference noted.

## Adding a year or a province

1. Copy the previous year's file, update every value from the sources, and update `retrieved`.
2. Keep `status` honest and record anything unverified in `notes`.
3. Add the new year's files beside the old ones (e.g. `tax/personal/2028/`); nothing in code changes. A projection year
   uses its own year's files, or the latest earlier ones grown with plan inflation, so later years stay estimates until
   their files exist. Federal and Ontario tax for a year must be added together (the app won't start with only one). A
   projection or calculator lists each table it read in `engine.tables`, a year file with its year (a projection: those
   its booked amounts, its checks, each year's tax and contribution room came from, so a plan without a corporation
   lists no corporate tax) and the first year it stood in for (`estimatedFrom`); a file is named there by the table it's
   registered with (`ReferenceTable`, beside its path in the bean config).
4. A province is its files and code: in each area a strategy, a bean of the province's own config there
   (`OntarioTaxBeanConfig`, imported by its root `app.OntarioBeanConfig`, which `app.ProvincesBeanConfig` imports), that
   the area collects into its `ByProvince` (personal tax `ProvincialTax` on its own `TaxTables` subtype, corporate tax
   `ProvincialCorporateTax`, the child benefit, the sales tax credit and its payment dates, the GIS top-up, probate,
   land transfer tax, payroll tax and HST), and for the results with a form of its own, its record
   (`PersonalTax.Provincial`, `PersonalTaxEngine.ProvincialEstateTax`, `ProvincialPartI`, `PayrollTax`) and its pages'
   labels. Its personal file has the core every jurisdiction shares (brackets, credits, dividend tax credit) plus its
   own programmes (Ontario's surtax, health premium, tax reduction and LIFT); a corporate file in Ontario's shape may
   still need its own strategy. A locked-in jurisdiction is a `LockedInJurisdiction` and its files.
