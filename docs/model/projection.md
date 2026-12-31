# The projection

## Scope

- Not covered: docs/model/README.md, Scope (unrelated co-habitants, spousal attribution's fair-value sales, a permanent
  policy's cash value growth/surrender/policy loans, infirm adult dependants shared by non-couples, and separation
  consequences beyond a separated year).
- Dated real estate purchases (with land transfer tax, home buyers' amount, FHSA qualifying withdrawals, and Home
  Buyers' Plan withdrawals), mortgages, rentals with CCA and change of use, dated sales with principal residence
  designations, corporate real estate, and dynamic borrowing on personal and corporate credit lines are modelled; the
  Lifelong Learning Plan stays in docs/model/README.md, Scope.

## Household and time

- Two taxpayers are a couple (married or common-law; `type` defaults to `MARRIED`) from a dated union (none listed: from
  before the plan) until separation or death; CRA treats both the same for marital status. At death, a separated married
  spouse remains a spouse for rollovers (ss. 70(6), 60(l), 146(8.9), TFSA successor holder) until `divorceDate`, whereas
  a common-law partner ceases to be one after 90 days apart (s. 248(1)). A common-law union's `startDate` is when they
  became partners under s. 248(1) (12 months of cohabitation or parents of a child together); `cohabitationStartDate`
  less than 12 months earlier is refused unless they share a child born by then. CPP's survivor cohabitation test reads
  cohabitation separately (docs/model/cpp.md). Marital status is derived from unions, separations, divorces and deaths,
  never stored.
- A taxpayer's periods abroad (`oas.periodsAbroad`) apply at any age and are read by every residence-dependent rule
  (spousal RRSP attribution, TFSA room, child and sales tax benefits, locked-in unlocking, GIS/Allowance, and OAS from
  65; before 65, OAS reads `residencyYears` and `residencyMonths`, docs/model/oas.md).
- Dependants are children (`type: CHILD`, default) or parents and grandparents of a taxpayer (`PARENT_OR_GRANDPARENT`,
  ITA ss. 118(6)(b), 252(2)), optionally scoped to specific taxpayers via `descendantIds` and optionally carrying a
  `lifeExpectancy` (at most 120). Both types qualify for dependant tax credits (caregiver, eligible dependant — at any
  age for a parent or grandparent — disability transfer, and medical expenses); child-only rules (CCB/OCB, GSTC/OSTC,
  child care s. 63, CPP children's benefits, RESP, shared custody, school/tuition transfer, and default freeze
  subscriptions) apply to `CHILD` dependants only. Dependants file single-person T1 returns when they have their own
  income, corporate dividends, RESP educational assistance payments, or (for children) post-secondary tuition
  (designating unused current-year tuition for transfer to their claimant parent); their tax balance or refund settles
  from their own sole cash account if they have one, else from the household's cash-flow account. Corporate dividends
  paid to dependants land in the plan and are taxed on their return under TOSI (ITA s. 120.4, warning `TOSI`); trust
  allocations paid to dependants still leave the plan with a warning (`TRUST_DEPENDANT_ALLOCATION`). Dependants may
  solely own `CHEQUING`, `SAVINGS`, `NON_REGISTERED`, `TFSA`, `FHSA`, and non-spousal `RRSP` accounts (excluded from the
  household's default drawdown order, cash-flow account selection, and parents' probate/deemed dispositions at death;
  their balances count in `familyShares` and `toHeirs` at the last death). Dependants who own a TFSA or FHSA accrue room
  starting in the calendar year they turn 18 (ITA ss. 207.01(1), 146.6), and working dependants accrue RRSP room from
  earned income on their own return (s. 146(1)); their FHSA and RRSP deductions and taxable withdrawals flow onto their
  own T1 returns. Transfers from parents into a minor dependant's irrevocable account attribute income (interest,
  dividends, foreign income, fund capital gains distributions) back to the funder until the calendar year the dependant
  attains 18 (ITA s. 74.1(2)), while capital gains on dispositions (s. 9(3)) and second-generation reinvested income
  stay on the dependant's return; setting `revocable: true` attributes both income and capital gains to the funder
  during their lifetime while resident in Canada even past age 18 (s. 75(2)). Adult child gifts (from age 18) carry no
  attribution unless `revocable: true`. A `CHILD_BENEFITS` transfer moves un-transferred child benefits into a child
  dependant's account funded by the child, exempt from minor attribution (s. 122.61). Active minor or revocable in-trust
  accounts emit a non-calculating `BARE_TRUST_REPORTING` warning for tax years ending on or after December 31, 2026 (s.
  150(1.3)). Each dependant's accounts, flows, and tax are rolled up per year in `HouseholdYear.dependants`
  (`DependantYear`: `opening`, closing `cash`/`registered`/`nonRegistered`/`closing`, `deposits`, `withdrawals`,
  `growth`, `accountIncome`, `dividends`, `trustDistributions`, `totalDistributions`, `income`, and `tax`, nominal and
  real) and across the plan in `PlanTotals.dependants` (`DependantTotals`: plan-end closing balances and cumulative
  flows, nominal and real; both omitted when the plan has no dependants).
- A taxpayer's or dependant's infirmity may hold for the whole plan (`infirm: true`) or over a date range (`infirmFrom`
  / `infirmTo`): under ITA s. 118(1)(a) C and s. 118(1)(d) ("at any time in the year"), a person counts as infirm in any
  calendar year overlapping the range.
- Child care expenses (line 21400) follow the personal tax calculator's supporting-person rules: spouses alive in the
  year and in the 60 days after it are supporting persons of each other; otherwise each deducts what they paid from
  their own account. Ontario's tax reduction reads the child's eligible individual under s. 122.6
  (docs/model/personal-tax.md, Conventions), and Ontario's CARE credit is refundable at T1 line 47900.
- Dated items (`starts`, `ends`, `closes`, `freezes`, income targets, realized gains) can reference a date or a plan
  event (birthday, retirement, CPP/OAS start, death, conversion, corporate closing) resolved against the plan's
  calendar. What starts at an event begins on its day (or the next day for a death or closing, which are the last day of
  the life or corporation); what ends at an event ends the day before. An unreached event acts as the plan's end (or
  never starts).
- Same-day payments (bills, transfers, tax) are funded together: each draws from its own account and the cash-flow
  account first, then the remaining need is drawn at once across funding sources with one withholding tier per account
  (Reg. 103(4)), shared back to earlier payments first. With `topUp: MONTHLY`, the first payment day of each month
  pre-funds the cash-flow account for that month's known net outflows (excluding minimum balances); any day still short
  draws as usual. Corporations fund same-day payments and `topUp: MONTHLY` the same way (except household funding
  dividends, which draw on their own day).
- Income is never assumed: pay comes only from `incomes` and `businesses`. Balances never go negative; unpaid amounts
  become a shortfall.
- **Unincorporated businesses (`businesses[]`)**: a taxpayer's own sole proprietorship (Form T2125, ITA s. 9; dependants
  refused) uses the shared `planning.business` types on a calendar fiscal period (s. 249.1(1)(b)), stopping at its end
  date or the owner's death. Income accrues daily and deposits at month end into `toAccountId` (default: cash-flow
  account) with no withholding, no spousal attribution (IT-511R para. 5), and no TOSI; running costs pay at month end
  (or on their payment dates when `frequency` is set) from the owner's funding chain (meals on line 8523 at s. 67.1
  shares, up to two `CONVENTION` events per business per calendar year on line 9270 under s. 20(10) — selecting the
  first two chronologically, tie-broken by input order on the same day, as an explicit planner's convention — with s.
  67.1(3) meal portions entered separately, other costs on line 9270; employer-only categories and `INVESTMENT_INCOME`
  deductions refused). A household expense's `businessPart` deducts its share on T2125 while the business runs
  (household still pays the full bill; `workSpaceInHome` routes to Part 7 line 9945 with s. 18(12)(b)/(c) carry-forward
  from line 7O into next year's line 7L; principal residence rent and property tax still count in full for Ontario
  occupancy cost, Taxation Act, 2007 s. 104(2), (5)). Proprietorship HST uses the shared `HstMethod`
  (`BusinessHstRequests`): quick-method assistance (collected less remitted, ITA s. 12(1)(x)) flows onto T2125 lines
  3D–3F / 8000, forgone input tax credits deduct on line 9270, net cash kept deposits monthly (or draws from owner
  funding if negative), and `HstAssociates` coordinates ETA s. 127(1), (2), (4) and Streamlined Accounting (GST/HST)
  Regulations s. 2(3)(b) thresholds across both proprietorships and corporations (as well as multiple proprietorships
  owned by the same person under ETA s. 123(1)). Net self-employment income feeds Schedule 8 Part 4/5 (alongside
  per-employer `t4Slips` when salaried), CPP earnings records, `CppElection` (s. 13(1.2) month when no employment
  income), RRSP earned income (s. 146(1), by sign per business), GIS base-year inputs and `CEASED_BUSINESS` statements
  (OAS Act s. 14(2)–(6)), and CPP Act s. 33(3) quarterly instalments alongside personal tax instalments.

## Flows

- Planned flows (pay, bills, transfers, benefits, loan repayments, tax payments) are dated; engine flows (withdrawals,
  withholding, deposits, registered transfers, death payouts, funding dividends, investment income, realized gains) are
  booked as each year runs. On any day, flows execute in one order for both households and corporations: inflows, then
  outflows, then internal transfers.
- Each calendar year's run holds only its own days. A corporate December 31 instalment or payroll remittance whose
  payment date rolls into January (Interpretation Act s. 26) is paid in the next year's run (`taxInstalmentsOwing` /
  `payrollRemittancesOwing` at year end, `lastYearTaxInstalments` next year): any funding sale and gain fall in the next
  year's T2 while the earlier T2 counts the instalment on time. A closing corporation settles it at close (or the day
  before a short wind-up year ending on or before its payment day). A plan starting in such a January has no opening
  field for the prior year's instalment, so opening cash is taken as after it is paid, and opening `taxOwing` is the
  last return's balance alone.
- **Cent-level booking**: every flow, investment distribution, holding value, adjusted cost base, benefit payment, and
  slip amount is booked at the cent (docs/model/conventions.md, docs/model/personal-tax.md, docs/model/payroll.md):
  - Scheduled pays, bills, transfers, investment distributions, holding growth/trades, ACB updates, and slips round half
    up to the cent; joint-account cost bases and shared payments split at the cent by largest remainder or running total
    so parts always add up to the whole.
  - Yearly-limit schedules (YMPE, TFSA dollar limit) are split across the year's scheduled payments by running total so
    the year's pays sum to the exact limit.
  - Withdrawals sized by the projection (RRIF/LIF minimums, net-amount gross-ups, shortfall dividend draws) round up to
    the cent within available balance/room so they cover at least what is required.
  - Room-capped transfers, capital/eligible pool dividends, cash-short cuts, and trust income payouts round down to the
    cent so they never exceed contribution room, CDA/GRIP, available cash, or trust income (s. 104(6)(b);
    docs/model/trusts.md).
- **Payments the returns deem** (T1 lines 45300, 45200 and 47900: the Canada workers benefit, the refundable medical
  expense supplement, the province's refundable credits, Ontario's CARE): each return's as the personal tax calculator
  gives them (`PersonalTax.paymentsDeemed`), each on its Step 6 line, off the year's balance, so paid with the refund on
  the balance-due day (December 31 in the plan's last year), booked as tax refunds (`sources.taxRefunds`). A rework of a
  settled year, or the last death's gains worked after the run, that changes them books the change in their total with
  the next balance (the estate's in the last year), beside the tax and not as tax.
- **Canada workers benefit advances** (s. 122.72): one-sixth of prior-year line 45300 is paid in July, October, and the
  following January (all in July if under $33 each), booked as tax refunds (`sources.taxRefunds`) and added back on
  line 41500. In the plan's last year, the post-plan January advance is netted against the December 31 balance and
  reported as `workersBenefitAdvanceAfterPlan`. The first year has no advances.
- **Bills and transfers**: a bill is booked for what was asked (unpaid portion is shortfall). A transfer is booked for
  what reached its target; unfunded, over-room, or blocked amounts stay in the source with a warning.
- **In-kind donations of publicly traded securities** (`Expense.inKind`): a `DONATION` expense naming a non-registered
  account in `fromAccountId` (household, or owned by `paidBy.corporationId` with full share, direct payment, and no
  taxable benefit) liquidates holdings in that account directly to the charity up to the gift's fair market value on
  each payment date (funding any shortfall from the cash-flow account as a cash gift; post-closing corporate recurring
  expenses fall back to household cash). On a positive gain (ITA s. 38(a.1)), regular taxable capital gain is nil
  (preserving s. 47(1) identical-property pooling), with personal gains flowing through spousal attribution (s. 74.2(1))
  and joint per-holder cost bases to `giftedSecuritiesCapitalGains` for 30% minimum-tax inclusion on Form T691 (s.
  127.52(1)(d.1)), and corporate gains entering `giftedSecuritiesCapitalGains` and 100% mid-year CDA (s. 89(1),
  docs/model/corporations.md). Depreciated lots (`gain < 0`, s. 38(b)) route through the capital property calculator as
  ordinary dispositions (`Schedule 3` / `Schedule 6`, including superficial/suspended-loss rules). The full fair market
  value enters donations (`s. 118.1` / `s. 110.1(1)(a)`).
- **Direct registered transfers**: transfers between one person's TFSAs (s. 207.01(1)), RRSP to RRSP/RRIF (s. 146(16)),
  or RRIF to RRIF (s. 146.3(2)(e), retaining the year's unpaid minimum) move directly with no withholding and no room
  effect (a RRIF to RRSP is a withdrawal and contribution). Transferring a spousal plan into any of the annuitant's
  other plans taints the receiving plan as a spousal plan of that contributor going forward (s. 146(1)), subject to
  spousal attribution (ss. 146(8.3), 146.3(5.1)) on subsequent withdrawals (judged by date against
  `separateAndApartPeriods`) and held under the attribution hold.
- **Pay and withholding**: pay carries gross, net, income tax withheld (by province of employment: the corporation's
  province, or `provinceOfEmployment`, else province of residence), and CPP/EI deducted. Bonuses (`bonusToId`) are
  withheld against the regular pay in their period (docs/model/payroll.md). Unrecoverable employee CPP/EI paid by the
  employer is added as employment income with no cash movement. Monthly OAS recovery tax withholding (ITA s.
  180.2(3)–(4)) is deducted from each OAS pension payment (`DefaultAccountProjector.withOasRecoveryWithholding`) using
  the base taxation year's adjusted income known by the end of the preceding year (`year - 2` for January–June,
  `year - 1` for July–December, including `opening.yearBefore` and `opening.twoYearsBefore` when provided): each OAS
  payment is deposited net while keeping gross OAS income on T1 line 11300 and crediting the withheld tax on line 43700,
  reconciled on the return (s. 180.2(2); docs/model/oas.md). The supplement and the Allowance are paid whole with no
  recovery tax withheld.
- **U.S. social security benefits** (`incomes[]._type: US_SOCIAL_SECURITY`): a person's benefit as the plan gives it, in
  Canadian dollars, paid from outside the plan into its account with nothing withheld (Canada-U.S. Tax Convention Art.
  XVIII(5)(a) leaves the tax to Canada). Each year's benefits go to the personal tax calculator's
  `usSocialSecurityBenefits` (line 11500, never eligible pension income, docs/model/personal-tax.md) and the person's
  `usSocialSecurityBenefitsSinceBefore1996` (s. 110(1)(h)) to its field of that name. A convention, as the plan's CPP
  and OAS are: left without a growth, the amount rises each year with the plan's inflation (the U.S. benefit follows the
  U.S. CPI-W, which a plan has no rate of; a growth of its own, `NONE` or `RATE`, is the alternative a plan can give);
  left without `starts` it is paid from the plan's first day (already in pay), and without `ends` while the person
  lives. A survivor's benefit after a death is an income of the survivor's own, starting at the death. For the GIS it is
  pension income (OAS Regulations s. 14(f)) and for the province's top-up private pension income (docs/model/gis.md).
- **Start year before plan start**: for a plan starting after January 1, the start year's T1 and T2 include the full
  calendar year's pre-start income and deductions without moving cash (already reflected in opening balances): pre-start
  pays (`taxWithheldBeforeStart`, `payrollDeductionsBeforeStart`), instalments (`taxInstalmentsBeforeStart`), government
  pensions, outside dividends, `opening.netSupplementsPaidBeforeStart` (T4A(OAS) box 21), plan-corporation dividends
  (`paidBeforeStart`), and account earnings (`SlipsBeforeStart` / `interestBeforeStart`, or accrued from January 1 to
  the day before start using opening holdings' yields/rates). Pre-start slips route to their respective T1/T2 lines (T3
  box 26 to line 13000 / T2 property income, T3 box 21 to Schedule 3 line 17600 / T2 Schedule 6 Part 4, T5 box 18 to
  Schedule 3 line 17400 / T2 Schedule 6 line 875). A plan starting January 1 refuses pre-start fields. Pre-plan base
  years (`opening.yearBefore` and `opening.twoYearsBefore`) seed `BaseYearIncomes` so year-1 CCB, sales tax credits,
  GIS/Allowance, and monthly OAS recovery withholding (s. 180.2(3)–(4)) can run from the plan's first year; where
  omitted, benefits start the July after the plan's first year.
- **Household debts** (`debts`: `MORTGAGE`, `LINE_OF_CREDIT`, `PORTFOLIO_LINE_OF_CREDIT`, `HELOC`, `LOAN`) accrue
  interest at each scheduled payment period (`interestRate / paymentsPerYear`, or `max(0, primeRate + primeSpreadRate)`
  when quoted as a spread over `assumptions.primeRate`, rounded to cents, or Canadian semi-annual / monthly compounding
  for mortgages). With `payment` or `amortizationYears` set, each payment covers interest first and reduces principal
  until paid off; with neither set, the debt is interest-only and principal stays constant. Revolving facilities
  (`LINE_OF_CREDIT`, `PORTFOLIO_LINE_OF_CREDIT`, `HELOC`) can run dynamically inside the simulation when listed in
  `drawdown.sources` (`_type: "DEBT"`, requiring `interestDeductible: false` under ITA s. 20(1)(c)(i)), when
  `capitalizeInterest` is true (capitalizing monthly interest onto the balance up to available credit), or when a PLOC
  carries a `maxLtvRate` cap: PLOC borrowing floats at `maxLtvRate` against `securedByAccountId` (a household
  non-registered account or TFSA under ITA s. 146.2(4), assuming arm's-length commercial terms and no main purpose to
  benefit another person or partnership from the TFSA's tax exemption under s. 146.2(4)(a)–(b) so no Part XI.01
  advantage arises under s. 207.01(1); other registered accounts and non-investment accounts are refused), capping
  direct withdrawals and TFSA-to-TFSA transfers (s. 146.2(3)) from the pledged account and curing margin calls above
  `maintenanceLtvRate` from non-pledged cash first and then forced liquidation of the pledged account back to
  `maintenanceLtvRate`, emitting `MARGIN_CALL` (forced liquidation from a pledged TFSA is a tax-free withdrawal that
  restores TFSA room the next January 1 under s. 207.01(1) rather than realizing capital gains), while HELOC borrowing
  floats at `maxLtvRate` against `securedByPropertyId` subject to `combinedMaxLtvRate` (OSFI B-20 default 80%) less
  other debts secured on the same property (readvancing as a mortgage amortizes). Corporate revolving facilities support
  the same floating LTV, prime spread, capitalized interest, margin-call, and shortfall-funding (`drawOrder`:
  `BEFORE_INVESTMENTS` or `AFTER_INVESTMENTS`) mechanics. Closing balances reduce household net worth
  (`netWorth.household`) and are reported on `year.nominal.debts` and `year.household.debts`. When `interestDeductible`
  is true (money borrowed to earn income from a business or property, ITA s. 20(1)(c)(i)), interest paid each year is
  deducted as carrying charges on T1 line 22100 (split equally when co-owned). When `securedByPropertyId` names a
  property in the plan (such as a mortgage or HELOC registered on title), the debt's balance at death is passed as an
  encumbrance against that property to the probate calculator, reducing its probate value; unsecured debts and portfolio
  lines of credit (`securedByAccountId`, pledged against securities rather than real property) do not reduce probate. At
  an owner's death, a debt secured on a property passes with the property to whoever takes it (the surviving spouse or
  co-owner), its deductible interest theirs from then; if the property passes to an estate leaving the household, the
  debt stops at death and comes off `Estate.afterTaxEstate`. Any unsecured debt held alone stops at death (repaid from
  the cash-flow account if the estate stays in the household, or taken off `Estate.afterTaxEstate` if it leaves); a
  co-owned unsecured debt continues with the surviving co-owner (with the deceased's half taken off
  `Estate.afterTaxEstate` if their estate leaves the household).
- **Corporate expenses and taxable benefits**: a corporation's share of a budget expense is its own spending (reimbursed
  personal payments credit the payer's shareholder loan) and stops at corporate closing. A taxable benefit paid by a
  corporation for a person is non-cash income: employment income (s. 6(1)(a), T4 box 14, fully deductible to the
  corporation) if designated as employee or if the corporation pays them a salary in the plan; otherwise shareholder
  income (s. 15(1), non-deductible).
- Carry-forwards (tax balances, instalment bases, contribution room, capital losses, spousal RRSP attribution windows,
  GIS base income) are state carried across years, not flows.

## Accounts and investments

- **Investment income and gains**: cash interest and holding distributions accrue between flow dates and book at each
  period's end (foreign income net of foreign withholding tax, which reduces holding value). On a `NonRegisteredAccount`
  (household or corporate), `distributions` controls cash distributions: `REINVEST` (default) reinvests into the paying
  holding, `PAY_OUT` moves them to the cash-flow account (or corporate main cash), and `TO_CASH` moves them into the
  account's in-account `Investment.Type.CASH` holding (appending a synthetic zero-balance, zero-rate cash holding when
  none is listed) without adding to the paying holding's ACB. Return of capital reduces ACB when payable (s.
  53(2)(h)(i.1)), with any excess over nil realized as a capital gain (s. 40(3)) before reinvested units join ACB (s.
  47(1)). Realized gains, gains realized on purpose, harvested losses, and distributed capital gains are reported
  separately. Returns are net of fees; registered accounts are summaries by convention (listed investments inside them
  are untaxed).
- **In-account cash**: both `SummaryHoldings` (via `cashBalance` and optional `cashReturnRate`, default 0%;
  `investmentType` cannot be `CASH`) and `ListedHoldings` (via an investment with `type: CASH`; `ValidCashHolding`
  refuses `security`, `yields`, rollover elections, and share-dividend history fields, and its `annualReturnRate`
  defaults to 0%) can hold cash inside an investment account. Cash holdings earn interest at their rate, keep ACB equal
  to value with no capital gain or loss, and are excluded from `PropertyTrades` / capital-property reporting, death
  deemed dispositions, and in-kind donations (`Portfolio.withdrawInKind`). When `SummaryHoldings` carries a positive
  `cashBalance` or `DistributionHandling.TO_CASH`, `SummaryCashRule` draws cash first on withdrawals and buys the
  summary investment on deposits; under `ListedHoldings`, `GainOrderRule` sells cash first, default `TradingRule.buy`
  (`ByValueRule` and `GainOrderRule`) invests deposits into non-cash holdings when any exist, and `TargetWeightsRule`
  buys, sells, and rebalances across all holdings by target weights.
- **Transfers to a trust**: a non-registered account funding a trust (`transfers`) transfers its `amount` (default: all)
  on `date` (default: trust creation) after that day's payments, averaging ACB first (s. 47(1)): at cost to an alter ego
  or joint partner trust for the settlor's share (s. 73(1)), and at fair market value otherwise (s. 69(1)(b),
  docs/model/trusts.md).
- **Trading and rebalancing**: listed holdings follow their `trading` rule: `TARGET_WEIGHTS` (deposits buy underweight,
  withdrawals sell overweight; with `rebalance: YEARLY`, rebalanced every December 31 (a corporation's taxation year
  end) before intentional gains and loss harvesting), by value (default), or by gain per dollar (least first or most
  first). Holdings sharing a `security` within one owner's accounts are identical properties whose ACB is averaged by
  value before any sale (s. 47(1)); December 31 intentional gains (a corporation's, at its taxation year end) sell
  across all accounts of a security before buying back.
- **Loss harvesting** (`harvestLosses`, on by default): each December 31 after intentional gains, non-registered
  holdings below cost are sold and switched to a similar fund up to the owner's capital gains for the year (unused
  losses are left unrealized so they remain available at death under s. 111(2)). A harvested holding tracks two
  properties under one holding: the remaining original units (identical to the named `security`) and the switched-fund
  units (a distinct property with its own ACB). Original units are harvested first; remaining room can harvest the
  switched units back into the original security (unless original units were sold at a loss that same day).
- **Capital property calculator and superficial/suspended losses** (docs/model/capital-property.md):
  - At year end, the projection passes each owner's trades (dollars treated as units; named `security` identical across
    accounts, unnamed holdings unique to their account; deemed dispositions ordered after same-day sales) and
    affiliations (spouses, controlled corporations, registered plans, trusts) to the capital property calculator to
    produce Schedule 3 (personal) and Schedule 6 (corporate, at the cent) lines, superficial-loss denials/ACB additions
    (ss. 54, 40(2)(g)(i), 53(1)(f)), and corporate/trust suspended losses (ss. 40(3.3), (3.4)).
  - A denied loss is booked on the return of the one who disposed of the property, as the calculator names them (s. 54
    "superficial loss", s. 40(2)(g)(i)): units taken at a holder's death (ss. 70(5)(b), 70(6)) and sold afterwards are
    the taker's loss, though the account's part still names the deceased its owner in the request.
  - ACB additions from superficial losses take effect at the end of the 30-day period (s. 53(1)(f)).
  - A share's loss is less the dividends received on it (s. 112(3), (3.01)): each holding's dividends are kept by lot
    from the start date (its investments' `ownedSince` and dividends received before the plan) through every year of the
    plan, and a sale at a loss gives the calculator those on what it sold (docs/model/capital-property.md).
  - **Post-year-end reworks**: when later trades (corporate trades of the same year or January trades of the next year)
    render a prior-year loss superficial or realize a suspended loss, the projection reassesses the affected personal
    returns (updating tax, CWB, benefits, and T1A loss carry-backs, with extra amounts settled with the next tax balance
    or `taxOwing` / `household.overpayments` at plan end) and corporate returns (updating T2 tax, RDTOH, GRIP, CDA,
    carry-backs, and connected holders' Part IV, with extra tax reported as `reassessedTax`).
  - **Loss carry-backs**: personal net capital and non-capital losses are carried back according to
    `PersonalTaxPolicy.lossCarryBack` (docs/model/personal-tax.md) by re-running the elected preceding years. The refund
    is the earlier years' change; the loss year's own (what the reassessed years now carry into it: gifts, minimum tax,
    tuition they no longer claim) shows in its return filed again and is settled with its balance.
  - **Carry-backs decided after the run**: a death year whose final returns are filed with gains the run doesn't have
    (s. 70(5)) carries nothing back in the run: the plan's last year (its real estate's and shares' gains), and, where
    the plan has corporations, a year someone dies in whose shares no one in the plan inherits (taxed at that death; a
    year whose shares come to nothing waits all the same, its figures the same). After the run its gifts go back first,
    on the final returns with every gain but the shares' (the real estate's in), before the shares at death are worked
    (`HouseholdTax.carryGiftsBackBeforeShares`: docs/model/estates.md, Conventions, Gifts before the shares); then, with
    the shares' gains, its losses go back (`HouseholdTax.decideAfterRun`), so a gain absorbs the capital loss it meets
    (s. 111(8)), the gifts not again; each time the years from it carry in again, as a rework does, and the shares at
    death are worked again where the returns they're filed on moved, or an estate's balance did (the gains they deem
    must be those the decision read, or the projection fails; a death whose shares at death request is the same as
    before takes the calculator's answer again, not asked twice). What it changes of the tax the run filed is the
    estate's (the last death's and an earlier one's leaving the household: `taxOwing` of its year, the estate's `refund`
    or after-tax estate) and the rest the household's after the plan (the last year's `taxOwing`, `reassessedTax`, net
    worth).
  - **Gifts carried back at a death** (s. 118.1(1) "total charitable gifts" (c)(i)(B), s. 152(6)(c)): a final return's
    gifts of the year it leaves unclaimed go back to the year before, where the deceased filed it in the plan, as
    `PersonalTaxPolicy.giftsCarriedBack` chooses the year before's line 34000 (docs/model/personal-tax.md). The
    deceased's gifts of the year are their own gifts and, of the household's, those naming them the `donor` and those
    naming no one given on a day they had no spouse, each on or before the day of death (`giftsMadeByThem`); a couple's
    gift naming no donor stays the pool, the survivor's to claim (the owner, 2026-12-03: named donors only; the
    alternatives were half each while married, or all the deceased's). The household's pool is a couple's: a gift naming
    a `donor` who has no spouse or common-law partner on the gift's date (before a union, after a common-law separation
    under s. 248(1), after a divorce, or after a spouse's death), while another of the plan's people files a return in
    the year, is the donor's own (s. 118.1(1) "total charitable gifts" (c)(i)(A), a gift the individual made), which no
    one else's return may claim. A donation naming no one where the two taxpayers may not be spouses on a day it's given
    (including where a union has a start date and the donation's first day can't be read because `startDate` is left
    out) is refused (`DonorNamedWhereNotSpouses`): the plan can't tell whose it is. The year before is reassessed with
    the deceased's line 34000 raised and every other claim in it held as last assessed; the year of death is filed again
    without what went back (their own gifts first, then the pooled ones they made), every claim in it held at what it
    first chose, so its tax falls only by the minimum tax the reassessment carries into it (s. 120.2(1)(b)(ii)); at a
    death decided after the run (above), the deceased's own claim isn't held: their gifts went back before the shares'
    gains, and each filing of the final return, with or without them, claims its own of what's left. The refund, the
    year before's tax with the gifts less without (a loss carried back from the same year first, but at a death decided
    after the run, whose gifts go back before its losses, their claim sized with the losses taken first; the claims held
    among the gifts' change), is paid with the final return's balance, shown as `household.giftCarryBacks`; the year of
    death's own fall shows in its return filed again and is settled with the same balance; at a death decided after the
    run, past what the returns as filed with every gain but the shares' claim. `CarryBackBook` holds the gifts and the
    claims through a later rework of either year (a survivor's loss carried back, a loss found superficial): a credit
    past the year's tax is nil, never refused. The raise takes the year before's unclaimed earlier gifts first (s.
    118.1(2.1)), then the year of death's: a household's pool is claimed on one return a year, so a couple's year before
    can have pooled gifts left where the other has room. A death in the plan's first year carries nothing back: the plan
    has no return for the year before (docs/model/README.md, Scope). A will's gifts to charities
    (`charitableGiftsByWill`, docs/model/estates.md) are the deceased's final return's `estateGifts` (s. 118.1(1)
    (c)(i)(C)); what it leaves of them goes back after the year of death's own and pooled gifts
    (`CarryBackBook.GiftsLeft.estate`, the year before's `estateGifts`), the claim the same chosen one, and what both
    returns as last assessed leave is the estate's first T3's (`CarryForwardBooks`'s `estateGiftsLeft`); once that T3
    takes its share, what it leaves lost raises the final return, any separate return of rights or things, and the year
    before past the federal tax (for an estate without wind-up dividends, `CarryBackBook` works that T3 and raises all
    three; for an estate with shares, `SharesAtDeathCalculator` raises the final return per way after the shares T3
    claims and `CarryBackBook` raises the year before after the chosen way's T3 claims): the order is the planner's
    convention, docs/model/estates.md, Conventions.
  - **The year before a death** is filed foreseen: the plan's dates give its return `diesNextYear`, and with it the
    limit of all of net income (Schedule 9 line 9, s. 118.1(1) "total gifts" (a)(ii)) in its own return, settled with
    its own balance rather than by a reassessment once the death is known: the figure is the law's as finally assessed,
    only the refund's timing differs.
  - **Closing corporations and s. 88(1) subsidiaries**: a closing corporation sells its holdings at the end of its
    closing day (`closingDate`, clamped to `endsOn - 1` on a wind-up) and earns no growth thereafter, settling its
    closing loan repayments, final tax, and wind-up payouts on `closingDate` (`OpenCorporateYear`). If it holds shares
    of another still-open plan corporation and is wholly owned by a corporate parent (s. 88(1)), those shares pass to
    the parent at cost (s. 88(1)(a)(iii), (c)(ii)) from the day after closing, and any unrealized suspended losses pass
    to the parent (ss. 87(2)(g.3), 88(1)(e.2)) rather than being realized under s. 40(3.4)(b)(v)(B) (see also
    docs/model/corporations.md). Hypothetical wind-ups at death or freeze value the corporation as closed at year end
    before any next-January rework.
- **Spousal attribution and prescribed-rate loans** (ss. 74.1(1), 74.2(1), 74.5(2); docs/model/spousal-attribution.md):
  non-registered and cash accounts track each owner's funders by share (`Funder`, keeping direct spousal loans
  `spousalLoans` distinct from gifts; opening balances and reinvested income are the owner's own, so secondary income is
  not attributed). Each period's income and each disposition's gain or loss (including deemed sales at death) are
  attributed by date through the spousal attribution calculator (respecting `livingApartElection` under s. 74.5(3)(b)
  for married couples living apart). Qualifying direct spousal loans (`spousalLoans`, pre-start or advanced on `date`,
  bearing at least the prescribed rate on `date` or an arm's-length commercial rate `interestAtArmsLength`) accrue
  simple daily interest modelled as settled on December 31 each year (rather than exercising s. 74.5(2)(b)'s January
  1–30 following-year window), keep investment income and gains on the borrower, and include paid interest on the
  lender's T1 line 12100 (s. 12(1)(c)). Under s. 20(1)(c)(i), the borrower's carrying-charge deduction on line 22100 is
  capped at interest accrued on the borrowed principal still used in income-earning taxable property (`toAccountId` and
  transfers into the borrower's other income-earning taxable accounts, scaled down pro rata when funds move into
  0%-yield cash, registered/exempt accounts such as a TFSA or RRSP, living expenses or taxes, or trusts). Failing the
  rate test, setting `interestPaid: false`, listing a year in `missedInterestYears`, or falling short on December 31
  settlement (`SPOUSAL_LOAN_INTEREST_UNPAID`) attributes investment income, gains, and deductible carrying charges to
  the lender, with missed interest permanently disqualifying all subsequent years under s. 74.5(2)(c);
  `year.household.spousalLoans` reports balances, rates, interest, and `qualifies`. The plan keeps the books (the
  principal still invested, the interest due and paid); the spousal attribution calculator decides the law on them: the
  s. 74.5(2) exception (`excepted`) and the deductible interest (`deductibleInterest`). A mixed freeze's redemption
  dividend is the corporate attribution calculator's `deemedDividend` (s. 84(3)). Unpaid spousal loan principal is not
  settled out of estate cash when either spouse dies. TFSA withdrawals are treated as the holder's own money.
- **Registered account rules and excess taxes**:
  - Draw eligibility is rule-driven: group RRSPs from retirement, LIRAs once converted to a LIF, spousal RRSPs once free
    of attribution (pooled across all spousal plans from the same contributor, s. 146(8.3); held unless attribution is
    allowed).
  - Forbidden deposits (into RRIF, LIRA/LIF, deceased's TFSA/RRSP, or TFSA past room) are refused with a warning.
  - RRSP excess contributions pay 1% per month on cumulative undeducted premiums past the deduction limit and $2,000
    buffer (from the year after turning 18; ss. 204.1(2.1), 204.2(1.1)). In non-last years, `YearRoom.settleExcessTax`
    defers the Part X.1 excess tax to next year's `TaxPaymentSchedule` within 90 days after year end (ITA s. 204.3(1),
    adjusted past holidays under Interpretation Act s. 26), settling on December 31 only in the plan's last year.
    Undeducted premiums (`undeductedRrspPremiums`, H + I - J) are tracked separately from unused contributions left to
    deduct: withdrawals (including spousal-plan withdrawals attributed under s. 146(8.3)) reduce undeducted premiums
    without reducing the deduction pool.
  - TFSA over-contributions pay 1% per month on the month's highest excess; withdrawals restore room on the following
    January 1. Part XI.01 excess tax is scheduled on June 30 of the following calendar year (ITA s. 207.07(1)), adjusted
    past holidays and settled on December 31 only in the plan's last year.
  - **FHSA** (docs/model/fhsa.md): a person is tracked from an FHSA account, or opening FHSA figures, in the year it's
    opened (`openedYear`, the opening's first-opened year, else the plan's start year; none before 2023, nor before the
    person is alive). `FhsaRoomBook` hands the year's figures to the FHSA calculator (participation room, annual limit,
    unused contributions, carry-forward, the 1% monthly tax on an excess, RC728 and Schedule 15). A deposit stops at the
    participation room left (as a TFSA's does; none once the maximum participation period has ended); the year's
    deposits are booked at the year's first day and its withdrawals at December 31 for the calculator, a qualifying
    withdrawal (its first one's year kept) tax-free, a transfer to an RRSP or RRIF direct (no RRSP room used, no
    withholding), another withdrawal taxable (T4FHSA, line 12905); the deduction on the return is the calculator's
    maximum deduction within the available contributions. Part XI.01 excess taxes (TFSA and FHSA) are scheduled on June
    30 of the following calendar year (ITA s. 207.07(1)), and Part X.1 (RRSP) and Part X.4 (RESP) excess taxes within 90
    days after year end (ITA ss. 204.3(1), 204.92), each adjusted past holidays (Interpretation Act s. 26) and settled
    on December 31 only in the plan's last year. On December 31 of the year the maximum participation period ends
    (`FhsaMaturity`, s. 146.6(1)), a balance rolls tax-free into the holder's highest-ranked RRSP or RRIF, or with none
    is withdrawn as taxable FHSA income. At a death (`AccountsAtDeath`), an FHSA is always sent to the property at death
    calculator: a surviving spouse who takes it (by `beneficiaryId` or default `passesBy`) succeeds as its holder
    tax-free; otherwise its distribution (`fhsaBeneficiaryDistribution`, ITA s. 146.6(14)) is taxed on a living named
    beneficiary's T1 (line 12906) or on the estate's first T3 (line 12) where the estate takes it.
  - **RESP** (docs/model/resp.md): `RespBook` keeps each plan's pools (contributions, the assisted ones among them, the
    grants, the Canada Learning Bond, the accumulated income) and each beneficiary's lifetime figures. Contributions are
    booked as made; on December 31 the year's contributions are shared equally among the beneficiaries with grant room
    (all of them when none has) and the RESP calculator gives each the grants and the bond, deposited to the account
    (the grant tested on the family's adjusted income of the second year before, the Canada child benefit's base year
    for January, the bond on the year before's, its base year from July: docs/model/resp.md, In the projection), each
    contribution dated on its actual day so contributions within the $50,000 lifetime limit earn CESG (CESR s. 4(1)(d))
    and refunds while the subscriber has an excess are split into `EXCESS_WITHDRAWAL` first (spared grant repayment and
    additional-CESG bar when the year's excess is at most $4,000, CESR ss. 4(3)(c), 5(2)(d), 11(2)) and
    `NON_EDUCATIONAL_REFUND` for the remainder; the Part X.4 tax on an excess is worked on the year's contributions on
    their days and scheduled within 90 days after year end (ITA s. 204.92; settled December 31 in the plan's last year),
    each subscriber's excess for each beneficiary carried into the next year until withdrawn (the opening's
    `excessContributionsByBeneficiary` the first). A withdrawal to a beneficiary at school in the year is an educational
    assistance payment first (within the grant and income pools and the payment's limit, taxed on the student's return),
    the rest a refund of contributions; with none at school it is a refund, the grant on the assisted contributions
    repaid (unless spared as an excess withdrawal within $4,000), the additional grant barred from it through the second
    year after, and what it returns of each beneficiary's contributions netted from the 16-and-17 rule. Post-secondary
    expenses marked `schoolCost: true` draw from the student's live RESP(s) first (EAPs before contributions), and
    `eapDrawdown` (`LOW_INCOME` or `FULL_ROOM`) draws available EAP room automatically at year end while a beneficiary
    is enrolled. Family plans (`family: true`) enforce s. 146.1(2)(j) eligibility and stop accepting contributions once
    no living beneficiary is under 31. After a subscriber's death, any remaining Part X.4 excess of the deceased
    continues to be taxed (s. 204.91(4)) until withdrawn. The plan ends in the year the calculator gives (s.
    146.1(2)(i)): the grant and bond accounts repaid as the calculator gives on the accumulated income payment, the
    contributions to the subscriber tax-free, the rest an accumulated income payment rolled to the subscriber's RRSP
    within its room (when `rollAipToRrsp`) and the remainder taxed with Part X.5's additional tax. A beneficiary who has
    died or isn't yet born gets no grants or bond. At the subscriber's death a joint plan (`coOwnerId`, spouses or
    former-spouse co-parents) passes outside the estate to the surviving joint subscriber; otherwise the account passes
    as held (no disposition, no tax) to the spouse who takes it by `passesBy` (default the primary will) and outlives
    the year, or stays in the estate. The plan's end isn't worked in a year its subscriber isn't alive, and the property
    at death page's request leaves an RESP out.

## Drawdown and funding

- Drawdown `sources` cover shortfalls in order (default: accounts in listed order), mixing `ACCOUNT` entries (including
  on-demand shareholder loans), revolving `DEBT` facilities (LOC, PLOC, HELOC), and corporate `DIVIDENDS`.
- Income targets set a floor (topped up on December 31 from the target's `sources`), a ceiling (stopping RRSP/RRIF
  shortfall draws there), or both. A household `gisCeiling`, where given (its amount defaults to `GIS_THRESHOLD`), caps
  RRSP/RRIF shortfall draws by combined living-spouse GIS-countable income (excluding OAS; intraday check omits
  interest, dividend gross-up, and the employment exemption). The named strategy `UNDER_THE_GIS_THRESHOLD` orders
  sources non-registered, corporations, TFSAs, then registered, with `gisCeiling` from the earliest OAS start.
- `EQUALIZE` and `PROPORTIONAL` level gross withdrawals across spouses so net proceeds cover the need. Under `EQUALIZE`,
  if living spouses tie exactly on net income (line 23600) on December 31 (neither dying, not the plan's last year)
  where a tie-sensitive rule applies (such as Ontario's tax reduction, Taxation Act, 2007 s. 20(2)), a $1 `FILL` draw is
  tried for each spouse and kept if it lowers household tax (first listed on a tie). Search-chosen RRSP deductions are
  rounded to the cent.
- Cash account minimum balances are spent last, immediately before a shortfall.

## Property and insurance

- Real estate is valued at each year end and reported beside net worth, not in it; running costs are budget expenses.
  `RealPropertySales` processes dated purchases (`LandTransferTaxCalculator`, adding LTT and closing costs to ACB,
  funding net of mortgage advances with optional FHSA qualifying and HBP withdrawals, claiming the s. 118.05 first-time
  home buyers' amount on T1 line 31270, and initializing building CCA state from `buildingShareOfCost`), rentals and
  depreciable buildings (`RealPropertyCalculator`: T776 net rental income/losses including mortgage interest and Class
  1, 3, or 6 CCA subject to Reg. 1100(11) and corporate Reg. 1100(12), tracking UCC and `ccaAllowedAfter1984`, plus
  monthly rental cash flows), whole changes of use (ss. 45(1)–(4), 13(7)(a)–(b)), sales with family-unit principal
  residence designations (`ResidenceDesignations` and `RealPropertyCalculator`), corporate real estate (with short
  closing-year proration), and death dispositions (`PropertyAtDeathCalculator`, including s. 70(6)(e) building rollovers
  and recapture/terminal loss to T1 line 12600; docs/model/real-property.md).
- Life insurance pays premiums until term/premium years end or the insured dies. Death benefits are tax-free and
  received `claimPaidDaysAfterDeath` after death (default 0; post-plan delays are booked on the plan's last day); a
  corporate beneficiary adds benefit less ACB to its CDA on the receipt day (s. 89(1)(d)). Corporate premiums on a
  policy payable to a person confer a taxable shareholder benefit booked (`DefaultLifeInsuranceProjector`) to the
  insured if an individual shareholder (ITA s. 15(1)), else to the beneficiary if an individual shareholder (s. 15(1)),
  else shared among the individual shareholders by holdings (s. 56(2)) — or none if the corporation has no individual
  shareholders.
- Permanent policies read cash surrender value and ACB by policy year from `values` (a corporate permanent policy
  without `values` has nil cash value and warns `CASH_VALUE_NOT_GIVEN`). At death, CSV counts in share valuation under
  s. 70(5.3) (including corporate policies on non-arm's-length individuals); at an estate wind-up, in-force corporate
  policies are disposed of at CSV/ACB (ss. 148(7), 84(2)(a); docs/model/shares-at-death.md), or taken in kind by an
  earlier estate winding up a corporation. A corporation's claim on the death of an earlier estate's deceased is
  received by the day before that estate's wind-up of it, or its redemption of the estate's shares, at the latest. A
  subsidiary closing under s. 88(1) passes in-force policies in kind to its parent at ACB (no s. 148(1) gain); closing
  without a sole corporate parent while a policy is in force is refused.
- If a personal policyholder dies before the insured, the policy rolls over at ACB to a surviving resident spouse (s.
  148(8.2)); otherwise it is deemed disposed of at CSV (ss. 148(7), 148(1)) on the final return and passes to the
  owner's estate.

## The first death's shares

- A first death whose shares the spouse takes, where a holding elects some out of the rollover (s. 70(6.2)) or either
  spouse isn't resident in Canada immediately before it, asks the shares at death calculator for the gain on the final
  return and what each class costs the spouse (docs/model/shares-at-death.md, In the projection, First death). Its value
  is the corporations' death year as closed, and in step the corporations close their year after the household files it,
  so the final return can't read it within one run. The first deaths are a round input, as the closings' payouts are
  (`FirstDeaths`, carried by the payment rounds): worked after a run from its corporations' death years and fed into the
  next run's household year (the gain on the final return) and its holders (`Shareholders.inherited`, the spouse's cost
  from the year after). The first run has none; the payment rounds run again until the gains and costs are the same as
  the run used (at most their eight runs). A plan with no such death adds no call and no run.
- Shares a trust's rollout distributed to the deceased cost them what the trust's year made them cost, which the trust
  rounds find: each trust round's first deaths read the distributed costs the round before found, and the trust rounds
  settle only once those are the ones the round ran with (a trust round more where the first's differ from none).

## The last death's shares

- The plan's `pipeline` (`distributedOnWindingUp`, `outlaysAndExpenses`): left out, no post-mortem pipeline is offered
  and every result stays as it was. Given, every corporation at the last death must be the deceased's alone
  (`PipelineHeldWholly`); the shares at death calculator is asked with `pipeline` on each of the deceased's holdings (a
  NewCo named `<corporation>-pipeline`, or with a number added where that id is taken, the outlays shared among the
  corporations by their value, all of them on the first where there is one holding or no value to share by, the s.
  84.1(2)(a.1) grind's two figures nil: the plan holds no shares from 1971 and claims no s. 110.6 deduction), and
  `PIPELINE` competes with the other ways on the plan's closing day. What the shares pay the estate is the calculator's
  `payoutToEstate` and `paidToEstate`, nothing worked out here (docs/model/estates.md, shares-at-death.md, In the
  projection).

## Side-by-side comparison

- `POST /api/v1/projections/compare` (`ProjectionComparator`, shared by `POST /api/v1/simulations/stress/compare` and
  `POST /api/v1/optimizations/compare`, and exposed as `projections-compare` in MCP) validates both `baseline` and
  `comparison` requests, projects them in parallel (`RunInputs.PLAN`), and returns `ProjectionComparison`:
  - `baseline` and `comparison` (`PlanSummary`): `startDate`, `retirementStartDate`, `lastYear`, `funded`
    (`firstShortfallYear == null`), `firstShortfallYear`, nominal and real `SummaryAmounts` (`toHeirs`,
    `afterTaxEstate`, `grossEstate`, `finalReturnTax`, `corporateWindUpTax`, `probate`, `lifetimeTax`, `personalTax`,
    `corporateTax`, `trustTax`, `deathTax`, `governmentBenefits`
    [gross CPP, OAS, GIS, Allowance, and provincial supplement], `cpp`, `oas` [net of recovery tax], `gis`,
    `lifetimeSpending`, `shortfall`, and `lowestReserve`), and `warnings`. Unpaid probate (last-year estates or earlier
    estates leaving the household) is included in `probate`, `deathTax`, `lifetimeTax`, and yearly `totalTax` /
    `cumulativeTax`.
  - `fundingStatus` (`BOTH_FUNDED`, `COMPARISON_FUNDED`, `BASELINE_FUNDED`, `BOTH_SHORT`) and `deltas` (nominal and real
    `DeltaAmounts`, `comparison - baseline` with `amount`, `rate` as `diff / |baseline|` or `null` when `baseline` is
    zero, and `direction`: `FAVOURABLE`, `UNFAVOURABLE`, or `NEUTRAL`, with `lifetimeSpending` neutral).
  - `years` (`ComparisonYear`): chronological union of calendar years across both plans, reporting `ages`, per-year
    `fundingStatus`, `baseline` and `comparison` `YearSide`s (absent on years after that side ended, where its
    cumulative tax stays at its final total and yearly flows compare against zero), and `deltas` (`YearDeltas`).
