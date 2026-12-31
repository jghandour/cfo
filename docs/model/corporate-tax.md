# Corporate tax

## Scope

- Covered: federal and Ontario CCPC corporate income tax (`POST /api/v1/corporate/tax`, `corporate-tax` tool) — full T2
  return across Schedules 1, 2, 3, 4, 5, 6, 7, 21, 23, 33, 53, 55, 89, 500, and T2054, including notional accounts
  (RDTOH, GRIP, CDA), loss carry-backs and reassessments, instalments and balance-due day, corporate and s. 88(1)
  subsidiary wind-ups, and the passive income planner (`POST /api/v1/corporate/tax/passive-income`, passive income
  page).
- Not covered: `src/main/resources/scope/corporate-tax.json`,
  `src/main/resources/scope/corporate-tax-passive-income.json`, and docs/model/README.md, Scope.

## Sources

- Income Tax Act ss. 12(3), 18(1)(p), 20(1)(c)(i), 20(12), 38, 40(3), (3.3), (3.6), 47(1), 53(2)(a)(ii), 54, 55(2),
  (3)(a), 67.1, 69(5), 78(4), 83(2), 84(2), (4), 87(2)(aa), (z.1), 88(1), (1.1), (1.2), (2)(b), 89(1), (6), (14), 110.1,
  111, 112(1), (3), (3.01), 123–126, 129, 130.1(4)(b), 131(1)(b), 148(1), (7), (9), 150(1), 152(6), 157, 160.1, 161(7),
  181.2, 184(2), (3), 185.1, 186, 187, 248(1), 249(1), 249.1(1), 251, 256; Income Tax Regulations ss. 400(2), 402(1),
  5301, 8601; Taxation Act, 2007 (Ontario) ss. 26, 29, 31, 34, 116; Ontario Business Corporations Act ss. 22, 38(3);
  Interpretation Act ss. 26, 28, 37(1) (`src/test/resources/law/`).
- Forms and guides (`src/test/resources/forms/`): T2 (2026) and Schedules 1, 2, 3, 4, 5, 6, 7, 9, 23, 33, 50, 53, 55,
  89, and 500 (2026 edition: 2L, 2M, 2N, 2O); Guide T4012 (Rev. 25); T7B-CORP (2025); CRA Folio S3-F2-C1; Finance Budget
  2018 and June 2006 explanatory notes.
- Reference tables (`src/main/resources/reference/tax/corporate/2026/` and `payments/`); dividend gross-up/credit rates
  from personal tax tables.

## How it works

### Taxation year, province, and net income (Schedule 1 & Schedule 6)

- Fiscal period: `taxYearEnd` (T2 line 061, defaulting to December 31) and `taxYearStart` (line 060, defaulting to the
  day after the prior year-end, max 53 weeks under s. 249.1(1)(a); a month-end stays a month-end in leap years). A year
  may be one day, its start its end: a corporation wound up and dissolved the day its year began files its final return
  for that day (T4012, lines 060, 061 and 078), as the plan's wind-up the day after a year end does. Instalments,
  balance-due day, s. 78(4) 180-day window, business-limit proration (s. 125(5)(b)), and Ontario's split-rate weighting
  (TA 2007 s. 31(4)) all read the year's actual dates.
- Province: where the corporation has its permanent establishment (Reg. 402(1); multi-province allocation under Reg.
  402(3) is out of scope). In the plan, an omitted province defaults to where the holders of most votes live at start
  (warning if split across provinces).
- Schedule 1 net income (line 300): starts from booked income (`activeBusinessIncome`, investment income, dividends, the
  statements' gain or loss on disposal, less tax provision); adds back tax provision, amortization (104), the
  statements' loss on disposal (111), gifts (112), taxable capital gains (113), non-deductible meals/entertainment (121:
  50% under s. 67.1(1), 20% for long-haul truck drivers under (1.1), 0% for (2) exceptions), denied PSB expenses (s.
  18(1)(p)), and remuneration unpaid 180 days after year-end (s. 78(4), `unpaidRemuneration`, line 296); deducts book
  gain (401), capital dividends received (402), CCA (403), s. 20(12) foreign tax deduction (407), and prior unpaid
  remuneration paid this year (`earlierYearsRemunerationPaid`) and what of the dividends received s. 55(2)(a) deems no
  dividend (line 396: T4012's "certain items included in income that are not taxable", the statements having the
  dividend in full in amount A). Each property source is tracked separately for Schedule 7.
- Schedule 6: dispositions by part (`investmentIncome.schedule6`: A shares, B real estate, C bonds, D other; defaulting
  `capitalGains` to Part 4) plus `t5Slips[]` (box 13 interest -> Schedule 1/7; box 18 capital gains dividends ->
  Schedule 6 line 875). Qualifying gifts of publicly traded and other s. 38(a.1) securities
  (`investmentIncome.giftedSecuritiesCapitalGains`) enter Part 4 (D) and line 890 and are deducted in full at line 895
  before Q and R (0% inclusion under s. 38(a.1), so no Part I tax, AII/AAII, NERDTOH addition, or SBD passive-income
  grind, and no 25% taxable capital gain addition to the 75% charitable deduction limit under s. 110.1(1)(a) on the
  gift's FMV in `donations`). Capital losses on gifted securities remain allowable capital losses in `capitalGains`
  under s. 38(b). Line 890 totals the parts; R (line 113) is taxable gains in dollars, Q (line 210) full capital loss.
  Exact ordinary gains (including box 18) feed Schedule 7 AAII, and CDA receives 100% of `giftedSecuritiesCapitalGains`
  alongside the non-taxable share of `capitalGains`.
- Schedule 1 lines 401 and 111 are the financial statements' gain or loss on disposal of assets
  (`gainOnDisposalOfAssets`, `lossOnDisposalOfAssets`, at the cent, written in dollars), with T5 box 18's capital gains
  dividends: a loss there is in full, before s. 40(3.4)(a) suspends it or s. 112(3)(b) takes the dividends received on
  the share off it, which Schedule 6 and line 113 take instead; a suspended loss realized later (s. 40(3.4)(b)) is on no
  later year's statements. Amount A is worked back from net income for tax through them, so it is the statements' net
  income and the tax doesn't read them. Either given, the other is nil; neither given (a convention: the statements
  taken to be the return's), they are `capitalGains` and `giftedSecuritiesCapitalGains`, before s. 55(2)(c)'s deemed
  gain, which is no gain on the statements' (given or not, it reaches only Schedule 6 and line 113). A wind-up's own
  gains (its sale of what it holds, the shares it distributes in kind, its loss on a subsidiary's shares) are added to
  both, a loss on the shares to the statements in full: a holder's loss on a winding-up corporation's shares is reported
  with what s. 112(3)(b) took off it (`windUp.shareholders[].lessDividendsReceived`). The projection gives them where
  they differ: the year's gains plus what another owner's superficial loss added to the cost of what its year's sales
  sold (s. 53(1)(f), each addition's share as PropertyTrades.costMoved works it; its books have the cost it paid), an
  addition left in what it holds at a year's end, the year's or one a January rework found, followed into the later
  years' sales until they take it all, less what s. 40(3.4)(a) suspended (net of what (b) realized) and what s.
  112(3)(b) took off its sales and off its losses on the shares closing corporations paid up, a January rework that
  finds a superficial loss since leaving the statements as filed. Valuing shares by a wind-up (ShareValues), the
  wind-up's year's statements have none of the suspended losses it realizes (the books had them when sold): the day
  after, nil; run to the wind-up day, the year's as filed; at the deaths, the year's as asked less the closing's own
  sale and the shares paid up that day, in full.

### Business limit, taxable capital, and personal services business

- Business limit (T2 lines 410–428): $500,000 unassociated; in an associated group, allocated by Schedule 23 column 5
  (`businessLimitShare`, all members or none; nil if shares + `outsideAssociates.businessLimitShare` exceed 100%, s.
  125(3)(b), or if all zero, s. 125(2); the outside associates' share left out: Conventions, the agreement's policies).
  A second or later taxation year ending in the calendar year, associated in it and in its first one ending in it with
  another corporation, has the lesser of what that first year's agreement allocated it (`firstYearBusinessLimit`, that
  year's Schedule 23 column 6) and what this year's does (s. 125(5)(a); Ontario's the same percentage of its own limit,
  TA 2007 s. 31(5.4)(a), worked by its strategy); Schedule 23 column 6 stays this year's allocation, line 410 the
  lesser. Then prorated by `days / 365` for years under 51 weeks (s. 125(5)(b)). Then ground by the greater of the
  taxable-capital grind ($10M–$50M, s. 125(5.1)(a)) and the AAII grind ($50k–$150k, s. 125(5.1)(b); Ontario applies no
  passive-income grind, TA 2007 s. 31(5.5.1)), each on the years that ended in the preceding calendar year (Readings, A
  second taxation year ending in the calendar year). Business limit assigned under s. 125(3.2) (line 515, the total of
  `businessLimitAssignments`, T2 page 5's rows by recipient) reduces both federal and Ontario limits, the federal before
  its grinds and Ontario's after (Readings); the recipient's income from the assigner (`incomeFromPrivateCorporations`,
  Schedule 7 Part 7's rows by payer, their total line 615) qualifies only up to what is assigned it (line 625: a payer
  in the request's line 505 to it, one outside it's line 620 as the row gives it).
- The assignment's conditions (s. 125(3.2)), refused together over the whole request
  (`AssignmentsWithinTheirConditions`), each side checking what it holds: (a) an amount only on income from services or
  property provided directly (`incomeProvidedDirectly`, at most the income it's part of); (b) the assigner's taxation
  year ending in the recipient's (the recipient's year from its own request, or the assigner's row's `taxYearStart` and
  `taxYearEnd` for one outside it; the payer's `taxYearEnd` on the recipient's row for one outside it); (c) the amount
  at most A − B, B `deductibleAgainstSpecifiedIncome`, the amount as line 505 (or 620) takes it: the form is filed in
  dollars, so a typed $32,100.01 is assigned as $32,100, half up, with its `AMOUNT_TAKEN_AT_FORM_PRECISION` warning
  (docs/api.md, Errors and warnings), and is within an A − B of $32,100, where $32,100.50, taken as $32,101, is refused;
  with both in the request, the assigner's line 500 equal to the recipient's line 610 from it, and the recipient's row
  leaving out what the assigner gives. The total assigned is refused past the limit under s. 125(2) or (3) where the
  request gives it: $500,000 alone, the member's Schedule 23 percentage of it in an associated group, nil where the
  percentages pass 100% (s. 125(3)(b)). Decided: (c)'s B is named `deductibleAgainstSpecifiedIncome`: neither the Act
  nor a form names it, the Act's words are "deductible by the first corporation in respect of the amount of income
  referred to in clause (1)(a)(i)(A) or (B)", and those clauses are specified partnership income and specified corporate
  income (s. 125(7)), so "specified income" covers both; the alternative was `deductedAgainstOwnSpecifiedIncome`. An
  assignment with a corporation outside the request is expressed on its row, as the forms ask. Under Ontario Taxation
  Act, 2007 s. 31(1) ("A corporation may ... deduct"), the Ontario small business deduction floors at nil rather than
  turning negative when a s. 125(3.2) assignment exceeds the post-capital-grind Ontario limit. `nextYearBusinessLimit`
  reads `nextYear`'s group (or this year's if omitted).
- Taxable capital (s. 181.2): computed from Schedule 33 when `balanceSheet` is supplied (100% employed in Canada, Reg.
  8601), else `taxableCapital`, else prior year's (`opening.balanceSheet` or `opening.taxableCapital`, mutually
  exclusive).
- Personal services business (`personalServicesBusiness`, s. 125(7)): denied s. 18(1)(p) expenses added back; ineligible
  for SBD and general rate reduction; bears 5% additional tax (s. 123.5, line 555); income still adds to GRIP at 72%
  (Schedule 53 lines 150/190).
- Associated-corporation deemed active business income (`fromAssociatedCorporations`, s. 129(6), Schedule 7): interest
  from an associated corporation that is deductible from the payer's non-SIB, non-PSB active business (less `expenses`
  incurred to earn it, each capped to the interest/expenses reported) is excluded from Schedule 7 property income and
  aggregate investment income (`s. 129(6)(a)`, lines 032/092/715/745). For eligible rows (`payerNotACcpcOrElected`
  false), net `D` adds to `activeBusinessIncome` (`DD`), federal SBD (`line 400`) and Ontario SBD (`Schedule 500` `2A`)
  even when the recipient carries on a personal services business (`s. 129(6)(b)`). Where `payerNotACcpcOrElected` is
  true (`s. 125(1)(a)(i)(C)`), positive net `D` enters Schedule 7 line `540` (excluded from `activeBusinessIncome`,
  `line 400`, and Ontario `Schedule 500` under `TA 2007 s. 31(3)(a)` — taxed at the general rate and adding to GRIP),
  whereas a net loss (`D < 0`) reduces `DD` (`s. 125(1)(a)(iii)`). Associate rents and royalties are outside the plan
  (only interest is emitted by `CorporateTaxRequests`).

### Claims, charitable gifts, losses, and carry-backs (Schedules 2 & 4)

- Charitable gifts (s. 110.1(1)(a)): deductible up to 75% of net income (line 300), oldest first, carrying forward 5
  taxation years, counted by its own years (see Carry-backs below); `opening.donations` and `donationsCarriedForward`
  are keyed by the last day of the taxation year each was made in (Schedule 2 Part 6's year of origin; none after the
  opening's last day), this year's by its last day.
- Its taxation years (`TaxationYears`): `opening.taxationYearEnds` where given (s. 249.1(1)(a)'s 53 weeks: each end more
  than a day and at most 371 days after the one before, the last the opening's last day, every vintage's key one of
  them, else refused at the entry or the map), a full year before each past the earliest of them (a subsidiary's loss
  its winding-up passes on may be older); else the opening's last day, each vintage's key, and a full year before the
  next in each calendar year holding none of them (last year from the opening's `taxYearStart`). The wind-up reads them
  for the parent's year in which a subsidiary's loss year ended and for the subsidiary's own years back.
- Losses (s. 111): non-capital losses (including net capital losses deducted, s. 111(8)) expire after 20 taxation years,
  those of a taxation year ending before 2006 before any year the calculator takes (the 20 years apply to "losses that
  arise in the 2006 and subsequent taxation years", S.C. 2006, c. 4, s. 57(4); one ending after March 22, 2004 had 10,
  S.C. 2005, c. 19, s. 20(1), (3), an earlier one fewer: line 100 at the opening, a preceding year reworked alike),
  counted by its own years (Carry-backs below; oldest first via `nonCapitalLossesByYear`, keyed by the last day of the
  taxation year each arose in, Schedule 4 Part 6's year of origin, last year's by the opening's last day, none after it,
  and this year's own loss by its last day; a subsidiary's losses wound up into it are keyed by the last day of its
  taxation year in which the subsidiary's loss year ended, s. 88(1.1)(c), (d), a year after the year of receipt where
  the loss year ends after it does: the parent's next year's last day, its next years taken as full years); net capital
  losses carry forward indefinitely, each balance (`opening.netCapitalLosses`, the response's `netCapitalLosses`) keyed
  by the last day of the taxation year it was incurred in, as non-capital losses are, those carried back to an earlier
  year (`netCapitalLossesCarriedBack`) by their loss years' last days; a subsidiary's wound up into it in the year
  (line 205) each the parent's net capital loss for its taxation year in which the subsidiary's loss year ended (s.
  88(1.2); the year before, elected, (d)), keyed by that year's last day, each balance the subsidiary's return carries
  forward, to the cent (s. 88(1.2)(a): "to the extent that it was not deducted"), or, for a subsidiary outside the
  request, each `transferred.capitalLosses` row (its capital loss in full, line 205's row, to the cent) netted at the
  subsidiary's own fraction for its own loss year: the `inclusionRate` its return names (a stress case's blended year),
  else the one in force for that loss year, never the parent's. The amount is the subsidiary's net capital loss itself
  ("any net capital loss of the subsidiary ... shall ... be deemed to be a net capital loss of the parent"), never
  netted again; s. 111(1.1)(a)'s C is "the fraction required to be used under section 38 in respect of the taxpayer for
  the loss year", the taxpayer the parent and the loss year its year the loss is deemed of (s. 88(1.2)): always the
  parent's fraction for that year (the one its return named, else the one in force for it), never the subsidiary's. Line
  205 is their total in full at those rates, written once in dollars. Those not in the year of receipt's Schedule 4 (a
  winding-up commenced in it, or a loss year that ends after it) the parent's next year opens with as the subsidiary's
  row (`opening.woundUpSubsidiaries[].netCapitalLosses`; a parent itself wound up in the year carries it as it does its
  own balances, and its winding-up passes both on at the next tier, its line 205 there its line 280 and these, each its
  own net capital loss for its year it is deemed of, in full at its fraction for that year as its own are, never the
  subsidiary's, written once in dollars), dated the same way, each balance with the parent's rate for its year named
  where it isn't the one in force (the year of receipt's own, or an earlier year's as the parent's opening named it; a
  later year's is that year's own when it comes), and read beside the parent's own as those received in the year are. A
  row's loss deemed of the year itself (a subsidiary's loss year that ended after the year of receipt did) is not
  deductible in it (s. 111(1)(a), (b): losses of the years before and after, never the year's own): in lines 105 and
  205, it is carried forward under the year's last day with the year's own loss, at the year's rate, and deducted from
  the next year. One received in the year itself and deemed of it (its winding-up commenced before the year began, its
  loss year ended in the year) is the same: in lines 105 and 205, none applied, carried forward under the year's last
  day as the year's own, its row on the next opening without it, so the next opening holds both alike, as the
  corporation's own balances of the year (settled by an independent reading of the Act and the form). One elected the
  year's from a later year's ((1.1)(f), (1.2)(d): "for the purpose of computing the parent's taxable income" alone)
  stays on the row under the year's last day, deducted from the next year. One whose subsidiary loss year ended in this
  year and was elected into the immediately preceding year under s. 88(1.1)(f) is a preceding-year loss for Part I
  (deductible on line 130, ineligible on lines 901 to 903, 20-year expiry counted from the preceding year) while
  remaining a loss of this year for Part IV (s. 88(1.1), s. 186(1)(c), (d)): because s. 186(1)(d) caps any Part IV
  carry-back at what would be deductible under s. 111 in the target year, any unused part cannot be carried back on line
  911 (a loss of the preceding year is not deductible under s. 111 in that year) but may be carried back for Part IV on
  lines 912 and 913 where that preceding year commenced after the winding-up commenced (drawn before deemed parts and
  the year's own loss, reducing the preceding-year vintage carried forward). A non-capital one is the year's non-capital
  loss for Part IV (s. 88(1.1): "for the purposes of ... Part IV"): line 135 takes it as the year's own (s. 186(1)(c)),
  the earlier years' first, then the subsidiaries' part of the year's loss before the corporation's own (a convention:
  which part of the one loss a claim is of the Act leaves open; this keeps the own loss's room to carry back), and what
  it takes is that much less carried forward (s. 111(3)(a)(ii)). A carry-back (lines 901 to 903, 911 to 913, 951 to 953;
  s. 111(1)(a), (b), s. 186(1)(d)) is granted from the year's own loss left and from a subsidiary's deemed of the year
  where the preceding year it reaches began after that subsidiary's winding-up commenced (s. 88(1.1), (1.2): "any
  taxation year commencing after the commencement of the winding-up"), never where it began before ((1.1)(c), (d): "not
  deductible by the parent ... for any taxation year that commenced before the commencement of the winding-up"), the
  request cut there with the carry-back's warning. The commencement is the subsidiaryDistributions entry's for a
  subsidiary received in the year, the row's `windingUpCommenced` for one an opening carries (written on the next
  opening's row by the engine: the entry's day, else the day of receipt; a row giving none and no `distributionDate`
  reaches no preceding year). Each line is granted in turn, the first previous year's first; within it the deemed parts
  it reaches first, the latest-commenced first, then the own loss (a convention: which part of the one loss a line takes
  the Act leaves to the claim; this keeps the own loss, which reaches every year, for the years the deemed parts can't
  reach; line 135 takes the parts in the same order). With `precedingYears` given, a request past what Schedule 4 grants
  is refused. What a line grants of a part is at the cent (the balance left carried at the cent); lines 901 to 913 and
  951 to 953 write it in whole dollars, and lines 180 and 280 are amounts 1R and 2G less the lines as written (line 280
  floored at nil where whole-dollar rounding of lines 205, 225 and 951 to 953 leaves a negative dollar)
  (docs/model/conventions.md, A form's precision), the warning the request less what was granted. Each taxation year's
  balance left is carried under its own last day at its own rate, another ending in this calendar year as any other (s.
  111(8) "net capital loss" is each taxation year's). The response gives what line 332's deduction took of each loss
  year's balance at that loss year's rate (`netCapitalLossesClaimed`, s. 111(1.1)(a)'s A: the deduction's part from it ×
  C/B, at the cent, the oldest first). Each balance's part at the year's rate (A × B/C) is unrounded, as no provision
  rounds it, and so is their total, the most line 332 can take; line 332 alone is written, in dollars, and the A of the
  last balance it reaches at the cent. Deducted losses offset general-rate income first, then investment income, then
  small-business income. Non-capital losses may also offset Part IV tax (Schedule 4 line 135: earlier years oldest
  first, then current year under s. 186(1)(c), reducing carry-back room under s. 111(3)(a)(ii)); later-year carry-backs
  to taxable income (lines 901–903) cannot be applied to Part IV (lines 911–913 are separate under s. 186(1)(d)).
- Carry-backs (`claims.carryBack`, `precedingYears[]`): to each corporation's 3 preceding taxation years (s. 111(1)(a),
  (b), s. 186(1)(d): "the 3 taxation years immediately preceding"), counted by its own years (`TaxationYears`): lines
  901 to 903 (911 to 913, 951 to 953) reach its years ending the day before this one starts and the two before, each
  filed in the `precedingYears` entry that holds it, an entry of the calendar year it ends in, which may be the
  request's own (a June 30 corporation closing December 31, 2026 carries back to its years ending June 30, 2026, 2025
  and 2024). An entry is identified by its corporations' own taxation years, not its calendar year alone: where a short
  year puts two of a corporation's three in one calendar year, each is an entry of its own, both of that year
  (`PrecedingFilings`). A `precedingYears` entry is of a calendar year from three before the request's to its own; one
  holding a corporation of the request whose year is none of its three before is refused at its `taxYearEnd`, as is a
  corporation's year two entries hold. Each corporation's years are given latest first: an entry holding a year of a
  corporation later than one an entry before it holds is refused at its `year`. Entries are reworked by calendar year,
  then the later place in the request first, so each corporation's years in their order. Each reassessed year in the
  response names its calendar `year` and each corporation's year by its last day (`taxYearEnds`). The gifts' and losses'
  windows (s. 110.1(1)(a): "in the year or in any of the five preceding taxation years"; s. 111(1)(a); s. 186(1)(d)(i):
  "for any of its 20 taxation years immediately preceding") are counted the same way: a non-capital loss whose taxation
  year is the k-th before this one is deducted (line 130) or applied against Part IV (line 135) while k is at most 20
  and expires (line 100) at 21; a gift is deducted while k is at most 5 and expires at 6. Excess carry-back claims
  without `precedingYears` are trimmed with `LOSS_CARRYBACK_PAST_THE_LOSS`; with `precedingYears`, excess claims or
  unfiled target years are refused. Reassessments run chronologically through `year - 1`, propagating opening RDTOH
  changes (floored at nil per s. 129(4)) and opening GRIP changes (`C − G`, signed, including changes in
  `excessiveEligibleDividends`, when another corporation's carry-back moves a connected holder's Part IV and s. 55(2)
  gain — not a specified future tax consequence of the holder under s. 248(1) and s. 161(7)(a)), recomputing
  `claimsBeforeFutureTaxConsequences` for GRIP A (s. 89(1)), generating Schedule 53 Part 2 `futureTaxConsequences` rows
  (netted across the 3 years under s. 89(1) B without Schedule 53's per-year zero floor), adjusting connected holders'
  Part IV (s. 186(1)(b)), and reporting each reassessed year in `precedingYears[]`.

### Intercorporate dividends, Part IV, safe income, and elections (Schedules 3, 53, 55, 89, T2054)

- Connected vs. portfolio dividends (s. 186): connected if the recipient (with `notAtArmsLengthPersons`) controls >50%
  of voting shares (s. 186(2)) or owns >10% of votes and FMV (`payerShareholdings`, voting rights included, s.
  186(4)(b)(ii)); otherwise portfolio (38⅓% Part IV, s. 186(1)(a)). Connected Part IV (s. 186(1)(b)) is the recipient's
  share of the payer's dividend refund (from the payer's return if in the request, or supplied columns I/J if outside).
  The refund is the payer's "for its taxation year in which it paid the dividend" (s. 186(1)(b)), and Schedule 3 asks a
  line for each of the payer's tax years where the year ends differ (column D, line 220), so a row may give a payer in
  the request's figures too, with that year's last day (`payer.taxYearEnd`): the row is then read as the holder's return
  gives it and the payer's own return in the request isn't read for it, neither its refund nor its elections (the
  dividends as received) nor its safe income account. That is another of the payer's taxation years than the one in the
  request, or that one as the holder's return reported it before the payer's year ended (a holder whose year ends
  first). Without the day, a payer in the request's figures are refused (`KnownCorporations`): its return gives them.
  Each portfolio T5 row is written in whole dollars on Schedule 3 before totalling line 320 (which can exceed line 300
  by rounding, creating a $1 non-capital loss).
- Dividends designated by a trust (s. 104(19), `designatedByTrustId`): a portion of a taxable dividend a trust received
  on the payer's share, designated to the corporation, is "deemed to be a taxable dividend on the share received by" it,
  so a row from the payer like any other: s. 112(1) on line 320, Part IV by s. 186(1)(a) or (b), GRIP E(a) and the
  ERDTOH/NERDTOH split for an eligible part, s. 55(2) where `safeIncome` is given as for any row ((2.1)(a): the
  deduction under s. 112(1); of (b), only (i) can apply, (ii) needing a share "held as capital property by the dividend
  recipient", and the trust holds it; (c)'s safe income is that on the trust's share). It is taken as the trust
  designated it: the payer's s. 185.1(2)(c) and s. 184(3)(d) proportions aren't applied again, the trust being the
  shareholder those deem to receive the separate dividends (`DividendsAsReceived`). Connection: s. 186(4)(b) asks what
  "the particular corporation owned", so it never reaches the trust's shares (s. 256(1.2)(f) deems them a beneficiary's
  for s. 256 alone); (a) reads s. 186(2), the trust's voting shares counted with the corporation's other
  non-arm's-length persons' where the trust is among `notAtArmsLengthPersons` (s. 251(1)(b): a beneficiary of a personal
  trust, s. 248(25)(a)), as `Connection` reads any holder. A designated row has no capital dividends (s. 104(20)'s
  designation is for other purposes, not s. 83(2) or the CDA) and no parts by day: both refused
  (`AsTheTrustDesignated`). No form line of its own: Schedule 3 takes it as any row from the payer. In the projection a
  trust's year-end payout out of its investments' income designates the portfolio's dividends to the corporation
  (`CorporateFlow.FromTrustInvestments`): one row by trust, the trust's investments its payer, from corporations it
  isn't connected with (s. 186(1)(a), the listed payers' shares none of its own); the payout's other income (box 26) is
  its income from property, aggregate investment income (s. 108(5)(a)), its gains (box 21) its taxable capital gain and
  CDA (s. 104(21), 89(1) "capital dividend account" (a)(i.1)), the rest cash with no income.
- Safe income (ss. 55(2), 55(2.1)(c), 55(5)(f)): when a non-wind-up `DividendReceived` supplies `safeIncome` and taxable
  dividends exceed it, (5)(f) splits the dividend into the lesser of it and the safe income ((i)) and the excess ((ii)),
  and s. 55(2) reaches the excess: "the amount of the dividend (other than the portion of it, if any, subject to tax
  under Part IV that is not refunded as a consequence of the payment of a dividend by a corporation where the payment is
  part of the series referred to in subsection (2.1))" is deemed not a dividend (excluded from s. 112(1), Part IV, and
  GRIP; non-eligible first, then eligible) and added to Schedule 6 capital gains (`safeIncomeCapitalGain`, 50% taxable,
  50% CDA). The portion subject to Part IV is an amount of the dividend as received, before (2)'s deeming and before the
  year's s. 186(1)(c), (d) loss offsets: the Part IV in respect of it over 38⅓%, so all of a portfolio dividend (s.
  186(1)(a)) and, from a connected payer, its share of the payer's refund over 38⅓% (s. 186(1)(b)). What of that Part IV
  is refunded as a consequence of a dividend paid as part of the series the engine can't trace (a s. 129(1) refund isn't
  of a particular Part IV), so a row gives it (`partIVRefundedInTheSeries`, none left out, refused past the Part IV in
  respect of the dividend or without `safeIncome`). Reading: the portion not refunded is shared between (5)(f)'s two
  dividends pro rata to their amounts, as the dividend's Part IV is (s. 186(1)(b)'s per-dollar proportion; under (a)
  every dollar bears 38⅓%), so the gain is the excess × (1 − the portion ÷ the taxable dividend), at the cent, half up;
  the words give the dividend's portion, not which part bears it (settled by an independent reading, 2026-12-03). The
  dividend s. 55(2) reads is the one as received, the payer's elections applied once: s. 185.1(2)(c) and s. 184(3)(d)
  deem the holder to receive its portions of the separate dividends, and (5)(f) then splits "a dividend any portion of
  which is a taxable dividend" as so received (`DividendsAsReceived`, which takes the excess out where the rows are
  read, never rewriting a row). Capital dividends are unaffected; related-party winding-up dividends are exempt under s.
  55(3)(a). The gain enters the capital dividend account on the day the row was received (`receivedOn`, given only with
  `safeIncome`, a day of the taxation year): CRA has it realized "at the time of the payment of the dividend" (Folio
  S3-F2-C1 ¶1.31.1), so a capital dividend paid later that year is tested against an account with it (s. 83(2)(a)), one
  paid the same day too (a day's other events before its dividends). Left out, the year's last day, with the year's
  undated gains, before the winding-up's capital dividend.
- Safe income on hand, kept by the calculator (ss. 55(2.1)(c), 55(5)(c), (f)): a corporation given its
  `openingSafeIncome` (last year's `safeIncomeOnHand.closing`) keeps the account, and s. 55(2) is taken to apply to each
  taxable dividend it pays another corporation of the request (the request's statement that (2.1)(b)'s purpose is met,
  as a row's own `safeIncome` is), but where the payer winds up in the year or the row is a winding-up's, as rows
  without a figure; a row from it gives no `safeIncome` of its own (refused, the year beside the refusal worked with the
  row's part, a refused claim being none claimed) and may give `receivedOn`. Each row's figure is the holder's part of
  the opening (`safeIncomeByHolder`, `SafeIncome.attributed`):
  - The year's account (`safeIncomeOnHand`): the opening, plus the year's income earned or realized that could
    reasonably be considered to contribute to the gain on its shares (`additions`), less the taxable dividends it paid,
    which take the opening down to nil at most (`reductions`: the year's income enters at the year's end, Timing below,
    so the year's dividends read the opening alone, as its holders' parts do), the closing next year's opening. The
    dividends it paid count the separate taxable dividends s. 184(3)(c) makes of its capital dividends past its account
    ("deemed to be a separate taxable dividend that became payable at the particular time") and those its winding-up is
    deemed to pay (s. 84(2), the payout's eligible and non-eligible dividends), though no holder's row from a payer
    winding up takes a part. The income is s. 55(5)(c)'s, "its income for the period otherwise determined", T2 line 300
    (the non-taxable half of its gains outside it; its s. 112 dividends in it); of it, what the corporation pays away
    can't contribute to the gain on its shares, so the year's tax as paid (line 770 less the dividend refund, with Part
    III tax), the year's gifts (Schedule 1 line 112) and the non-deductible part of its meals and entertainment
    (line 121) come off. A loss year's negative figure comes off the account too (s. 55(5)(c)'s income is the period's,
    so a loss nets against the years' income), which can take it below nil, the later years' income making it up first;
    dividends take the opening to nil at most (what they pay past it is paid out of other value, which no later income
    restores), and a part is never less than nil. Schedule 1's other additions (line 296's: remuneration unpaid 180 days
    after the year end, s. 78(4), and a personal services business's denied expenses, s. 18(1)(p)) stay in: the
    remuneration is deducted when it's paid, so taking it off now would take it twice; the denied expenses, paid away,
    are a simplification, the line not telling them apart.
  - Timing: the year's income enters at the year's end, so the year's dividends read the opening alone. The words reach
    income earned "before the safe-income determination time", which can fall within the year, but a return gives a
    year's income and not a day's: the simplification takes none of the year's, as CRA's practice takes the current
    year's only where it's determined to the time (interim statements, which a request doesn't carry).
  - A holder's part (a convention, the plan modelling one account a corporation): the opening in the proportion of the
    holder's taxable dividends from it in the year to all the taxable dividends it paid (the request's `dividendsPaid`
    and its s. 184(3)(c) separate taxable dividends; the holder's with its portion of those, s. 184(3)(d)(ii)), all of
    it where they're all the holder's. The separate dividends are the payer's return's, so where a payer keeping the
    account has any, the year is worked again with the parts given with them (the payer's own account doesn't depend on
    its holders' parts). The words give the income contributing to the gain on "the share on which the dividend is
    received"; where dividends are paid in proportion to the shares (one class), that is the safe income per share.
    Alternatives: by the shares' value (the request's fair market value per share), which gives an estate freeze's
    preferred shares a part of income that accrues to the common; by shares held, which gives a discretionary class the
    dividends past it nothing. The holder's own rows take its part in the order of their days (`receivedOn`, none last),
    each at most its taxable dividends; a row a trust designated to it (s. 104(19): "deemed to be a taxable dividend on
    the share received by" the corporation) is received on the trust's shares and takes its own part, at most its
    dividends as any row.
- Excessive eligible dividend designations (s. 89(1), s. 185.1, Schedule 55): Part III.1 tax is 20% on excess over GRIP
  less s. 185.1(2) elections (`excessiveDesignationClaims` per original dividend or total `excessiveDesignationElected`,
  line 180). Elected amounts become separate non-eligible taxable dividends (both for the payer's refund and pro rata
  for in-request recipients via `DividendsAsReceived`, by day when dated or across the year otherwise, excluding wind-up
  dividends). Artificial designations (`artificialEligibleDesignation`, s. 89(1)(c)) tax 100% of year eligible dividends
  at 30% on line 710 with no s. 185.1(2) election permitted.
- Capital dividends (T2054, Schedule 89, ss. 83(2), 184(2), (3)): tested immediately before each payable day
  (`capitalDividendAccountDays`, `lifeInsurance`); one T2054 row per day (`capitalDividendElections`: line 100 dividend,
  line 110 CDA ≥ 0, line 2A excess, line 120 date). Excess over CDA bears 60% Part III tax (s. 184(2)) unless elected a
  separate non-eligible taxable dividend under s. 184(3) (`separateDividend`, including `windUp.separateDividend`),
  which removes Part III tax, earns non-eligible refund (s. 129(1)(a)(ii)), and reclassifies in-request recipients'
  receipts as non-eligible dividends (deducting them from recipient CDA days by date via `CdaByDay`).

### Notional accounts (RDTOH, GRIP, CDA) and reassessments

- Opening accounts carry prior T2 year-end balances before prior dividends/refunds (GRIP line 590 before eligible
  dividends; ERDTOH/NERDTOH lines 530/545 before dividend refunds); `nextOpening` emits the same shape. `asAssessed`
  computes reassessment deltas in `reassessed`.
- The GRIP's adjusted taxable income (s. 89(1), B) is the Act's: taxable income less the small business deduction as the
  return writes it (line 430) × 100 ÷ its rate, written on Schedule 53's line 130 at the dollar, and the aggregate
  investment income. The form's own wording for line 130, the least of lines 400, 405, 410 and 428, differs by line
  430's rounding, up to $3: the Act binds. Schedule 53's Part 2, the three preceding years' full rate taxable incomes
  (s. 89(1) "general rate income pool" B; s. 123.4(1) "full rate taxable income" (b)(ii)), keeps that least amount, as
  the Act and the form both have it there.
- The response writes each RDTOH account as `{opening, additions, reductions, closing}`, which starts at line 520 less
  570 and ends at line 530 less the year's refund, and beside them T2 page 7's lines as the return has them
  (`refundableDividendTaxOnHand`: 520, 525, 570 and 530; 535, 540, 575 and 545). Schedule 500's Part 2 writes 2C, 2E, 2G
  (`businessLimitSubtotal`), 2I and 2M, 2N, 2O; 2A, 2B, 2D, 2F and 2K repeat lines written elsewhere. T2 page 9's
  summary is written as the return has it: line 770 (`totalTax`), 784 (`payments.dividendRefund`), 840
  (`payments.instalmentsPaid`, the year's instalments), 890 (`payments.totalCredits`, 784 plus 840, the other credits
  nil) and the balance, amount A minus amount B (`payments.balance`, negative a refund). The Part III tax is on none of
  its lines (s. 184(2): payable "at the time of the election"), so it stays apart (`partIIITax`; `netTax` holds it with
  the balance). The next opening carries the balance as `taxOwing` (the form's figure: the Part IV, Part III.1 and
  provincial taxes are in it, so it isn't s. 157(1)(b)'s remainder alone) and the Part III tax apart as
  `partIIITaxOwing`, both paid this year on last year's balance-due day (`payments.lastYearBalance`). That is a
  simplification of when the Part III tax is paid: s. 184(2) has the corporation "at the time of the election, pay a tax
  under this Part", so it is due on the day the election is made (the T2054's filing, no later than the earlier of the
  day the dividend became payable and the first day any part of it was paid, s. 83(2)), not with the year's balance; the
  engine pays it on the next year's balance-due day, or, in the plan's closing year, on the day that year closes.
- CDA tracks cumulative net gains (s. 89(1)(a), `cdaNetGains`: the non-taxable share of ordinary gains less losses plus
  100% of `giftedSecuritiesCapitalGains` under s. 89(1) "capital dividend account" (a)(i) / s. 38(a.1), dated via
  `CdaDay` when mid-year) and net life insurance proceeds over ACB (s. 89(1)(d), `cdaLifeInsurance`) separately, each
  contributing only above zero, plus capital dividends received less paid. `cdaBeforeDividends` reports available CDA
  before each event day.

### Instalments and balance-due day

- First instalment base (Reg. 5301(1), (3); TA 2007 s. 116(2)): prior year's Part I / Ontario tax prorated by
  `365 / priorYearDays` (if prior year < 183 days, the greater of that and `lastYearOfMoreThan182Days`). Part IV is
  excluded (s. 187(3)). Under Reg. 5301(6)–(7), an s. 88(1) subsidiary distribution adds the subsidiary's base to the
  parent's first base (applying to instalments due after the distribution day in the distribution year, and prorated by
  complete months elapsed from the parent's year-start in the following year); the parent's following-year second
  instalment base (`opening.secondInstalmentBase`, carried from last year's `payments.federalBase()`) already includes
  the distribution-year (6)(a) addition, satisfying (6)(d) without double-counting (T7B-CORP Appendix 2 Footnote 2).
- Instalment options (s. 157(1)/(1.1), TA 2007 s. 116(1), (4)): option 1 (`estimatedTax`), option 2 (first base), option
  3 (second base + remainder of first base), with `provincialInstalments` defaulting to the federal option. Under TA
  2007 s. 116(4), while a collection agreement is in effect and instalments are required under both the federal Act and
  the Ontario Act, Ontario requires the corresponding federal method (a differing
  `provincialInstalments.instalmentOption` is refused); an independent provincial option applies only when instalments
  are not required under both Acts. Each payment deducts 1/12 (or 1/4) of the year's dividend refund (≥ 0), due on the
  last day of each month (or quarter for a qualifying small-CCPC under s. 157(1.2)) counted from `taxYearStart`
  (Interpretation Act s. 28(c)), with a shorter final period getting its own payment (T7B-CORP Corporation C departs by
  counting complete quarters only). No instalments when either current tax or base is ≤ $3,000 (s. 157(2.1)), tested
  separately for the federal and the provincial tax, each at its own Act's threshold: the federal from
  `tax/corporate/payments/federal.json`, the province's from its own file (`payments/on.json`, TA 2007 s. 116(5): "not
  more than $3,000").
- Each day's instalment is two amounts, each payable under its own Act (s. 157(1): "pay to the Receiver General ... an
  amount equal to 1/12 of"; TA 2007 s. 116(1): "pay to the Ontario Minister ... an amount equal to one-twelfth of"):
  each Act's share worked on its own base and option, floored at nil on its own (option 3's remainder, the federal one
  after the dividend refund), and taken to the cent on its own; the day's instalment their total.
- Balance-due day (s. 248(1)(d)): 3 months after year-end if SBD was claimed this year or last (line 430 > 0) and prior
  taxable income (before carry-backs) did not exceed prior business limit (group totals if associated this year; members
  with `noTaxationYearEndedLastCalendarYear` or no opening contribute nil; s. 88(1)(e.9) adds wound-up subsidiaries'
  figures to the parent and zeroes an associated subsidiary's own post-receipt years for other members); else 2 months.
  A standalone first-year corporation has no preceding year, so 2 months.
- Instalment interest and penalties (`actualInstalments` → `payments.charges`): when `actualInstalments` is omitted,
  perfect on-time compliance is assumed (`charges` is null). When `actualInstalments` is given (including `{}` with no
  payments, meaning none paid — wrapped in a DTO so `{}` round-trips through JSON), actual payments sum to T2 line 840
  and `payments.charges` reports federal and provincial instalment interest and penalties:
  - **Required instalments for interest (s. 161(4.1), s. 161(7)(a); Ontario TA 2007 s. 119)**: for each jurisdiction
    whose instalments are required (tested against current-year tax before loss carry-backs / specified future tax
    consequences, s. 161(7)(a), and using monthly periods when `instalments` is `NONE` or non-qualifying `QUARTERLY`),
    the calculator evaluates the allowable methods (Option 1 using actual pre-carry-back current-year tax, Option 2
    using the first instalment base, and Option 3 using the second and first bases when `opening.secondInstalmentBase` /
    `provincialSecondInstalmentBase` is given — year-2 corporations pass `0` if Option 3 applies) and deems the method
    giving the least total instalments for the year (tie-broken by least no-instalment interest, and when Ontario locks
    to the federal method under TA 2007 s. 119, by least provincial total and debit interest).
  - **Offset method and daily compounding (s. 161(2), (2.2), s. 248(11), Reg. 4301(a); TA 2007 ss. 117(1), 118)**: debit
    interest compounds daily at the quarterly Reg. 4301(a) arrears rate (`tax/prescribed-rates.json` + 4% from
    `tax/corporate/payments/federal.json`) over actual calendar-year days (365, or 366 in a leap year) from each
    required instalment's `paymentDate` (Interpretation Act s. 26) to `balanceDue.dueDate()`; actual payments on or
    before `balanceDue.dueDate()` are allocated pro rata between federal and provincial required totals (approximating
    the TA 2007 s. 163 collection-agreement allocation) and earn contra-interest at the same rate from the payment date
    (or `taxYear.start()` for payments on or before it, s. 161(2.2)(b)(iv) + s. 164(3)(d)) to `balanceDue.dueDate()`.
    Net interest is floored at zero. Exact-to-balance-due compounding is used rather than intermediate per-event-date
    cent rounding (so T7B-CORP Corp D's no-instalment interest is $28,531.06 vs $28,531.05 step-rounded; net interest
    $16,101.00 and penalty $4,484.12 match).
  - **Instalment penalty (s. 163.1; TA 2007 s. 122)**: 50% of the excess of net instalment interest over the greater of
    $1,000 and 25% of no-instalment interest, computed separately for federal and provincial taxes from
    `tax/corporate/payments/federal.json` and `tax/corporate/payments/on.json`.
  - **Not modelled**: post-balance-due arrears interest (s. 161(1)), interest on penalties (s. 161(11)(b)), and refund
    interest on net overpayments (s. 164(3)).

### Corporate wind-ups and s. 88(1) subsidiary windings-up

- General wind-up (`windUp`): sells investments, settles corporate tax, returns PUC tax-free, and distributes the rest
  as s. 84(2) deemed dividends (capital up to CDA, eligible up to GRIP, then non-eligible). Fixed-claim classes
  (`redemptionValue`) are paid first (pro rata on shortfall, OBCA s. 22(4)(a)), and `remainingProperty` classes share
  the rest by `issuedShares` (including `otherShareholders`). Shareholder gain/loss is computed class by class (proceeds
  = returned PUC, s. 54(j)), reducing losses by dividends received (s. 112(3)(b)) except those meeting s. 112(3.01) (≤
  5% ownership with non-arm's-length persons and `ownedSince` ≥ 365 days before disposition), floored at nil share by
  share. Nil-distribution wind-ups still cancel shares for nil proceeds (s. 248(1)(b)(i)).
- Parent under s. 88(1) (`WindingUpIntoParent`): corporate holder owning ≥ 90% of every issued class with all other
  shares held at arm's length (`windUp.parentId`). Three paths:
  1. **Pay out before winding-up** (default): sells investments, pays PUC/dividends before winding-up begins (parent's
     gain is PUC over ACB under ss. 53(2)(a)(ii), 40(3); s. 88(1)(b)(ii) leaves no loss).
  2. **Distribute cash on winding-up** (`distributedOnWindingUp`): sells investments and distributes cash on winding-up;
     no s. 84(2) dividend or refund (s. 88(1)(d.1)); transfers RDTOH, CDA, GRIP, and losses via `transferredToParent`.
  3. **Distribute property in kind** (`propertyDistributed`, 100%-owned parent only): sells nothing; passes investments
     at cost amount (s. 88(1)(a), (c)) with optional s. 88(1)(d) bump (`bumpDesignated`, using `lastAcquiredControl`),
     and transfers RDTOH/CDA in the receipt year (Schedule 89 Part 2A, T2 lines 525/540; negative CDA parts pass too)
     and GRIP/losses in the following year (s. 89(6), ss. 88(1.1)/(1.2); optional `lossesToPrecedingYear` under
     (1.1)(f)/(1.2)(d) when winding-up commenced before the receipt year; non-capital and net capital losses refused
     beside `lastAcquiredControl` since s. 88(1.1)(e) same-business rules and s. 88(1.2)(c) pre-control net capital loss
     restrictions are out of scope).
- Shares distributed in kind (`windUp.sharesDistributed`): parent receives its share at ACB plus any s. 88(1)(d) bump;
  other holders at FMV (s. 69(5)).
- Life insurance policies (`windUp.lifeInsurancePolicies`): disposed of once by the first corporation up the chain not
  distributing property in kind — under `propertyDistributed`, passes at ACB (s. 88(1)(a)(iii), no bump); on a
  subsidiary cash/payout route, surrendered at CSV (convention); on an s. 84(2) wind-up to holders, distributed in kind
  at FMV (≥ CSV) with s. 148(7)/(1) gain (`max(CSV, ACB) − ACB`) taxed as Subdivision d other income (s. 56(1)(j),
  `lifeInsurancePolicyIncome`: excluded from s. 129(4) AII on Schedule 7 lines 032/092 so it receives the 13% GRR and
  72% GRIP addition instead of 10⅔% ART and 30⅔% NERDTOH, included in s. 125(7)(c)(ii) AAII on line 715 and on Part 6
  line 520).

### Passive income planner

- `PassiveIncomePlanner` is a planning wrapper around this calculator: it runs Schedule 7 for current-year AAII on
  non-portfolio income plus portfolio yields and computes next-year business limits (lines 410–428) across AAII levels
  in $10,000 steps from $50,000 to elimination (`eliminatedAt`), reporting incremental corporate tax, after-dividend
  shareholder cost, headroom, and portfolio balance thresholds.

## Readings

- Payer share values (s. 186(4)(b)): each class's `fairMarketValuePerShare` of a dividend's `payerShareholdings`, or of
  a subsidiary's `shareholdings` it winds up with (the wind-up's dividends are received from it), is read only where (b)
  decides, the corporation holding more than 10% of the payer's voting shares without controlling it ((a), s. 186(2)),
  and is required there (refused on
  `corporations[c].dividendsReceived[i].payerShareholdings.shareClasses[k].fairMarketValuePerShare` and
  `corporations[c].windUp.subsidiaries[j].shareholdings.shareClasses[k].fairMarketValuePerShare`); elsewhere it is
  neither read nor asked. A value of nil stands as stated: nil is not more than 10% of nil, so (b) is unmet. Not taken:
  a value left out read as nil, which leaves (b) unmet on a figure nobody gave.

- Connected eligible RDTOH (s. 129(4)(a)(ii)): follows Schedule 3 Note 5 — eligible dividends received at the payer's
  eligible refund (CC) per dollar of eligible dividends (line 465), plus non-eligible dividends at the payer's
  additional refund (II) per dollar of non-eligible dividends (line 470), capped at total Part IV on the dividend;
  remainder goes to NERDTOH.

- Losses against Part IV (s. 129(4.2)): `C = max(0, 38⅓% × (D + E) − (F + G))`, nil where negative by s. 257 (a
  formula's negative result is deemed nil), so the Part IV left to ERDTOH (A + B − C) is never more than A + B.

- Capital dividend timing (s. 83(2)(a)): each dividend is tested against CDA immediately before its payable day
  (including same-day gains, capital dividends received, and insurance proceeds).

- Ontario business limit (Schedule 500 2G): computed from T2 line 415 (`2C × line 415 / 90,000`) with no passive-income
  grind (TA 2007 s. 31(5.5.1), (5.6)); the small business income takes the least of 2A, 2B and 2G (2H), a standalone
  corporation's limit capped at its active business income first, which moves no figure. s. 31(5.5.1)'s A, "the amount
  that would, but for this subsection, be the corporation's business limit for the particular taxation year", is read as
  the Ontario business limit otherwise determined under s. 31(5) to (5.4) (2C), before (5.6)'s assignment and with
  nothing of the federal s. 125(5.1): "but for this subsection" can only name an amount this subsection changes, the Act
  names the federal limit by its section wherever it means it (s. 31(1)(b), (5.6)), and (5.6) takes the assignment off
  "the Ontario business limit ... under subsection (5.5) or (5.5.1)", after the grind. The alternatives (the federal
  limit after s. 125(3.1), which would take an assignment off twice; the federal limit after s. 125(5.1), which would
  bring in the passive-income grind Ontario left out) were read and not taken; Schedule 500's 2E agrees.

- The business limit assigned (s. 125(3.1), (3.2)) comes off the limit under s. 125(2) or (3) before s. 125(5)(b)'s days
  and before the grinds, where T2 page 4 takes line 515 off after both (line 426 less it, line 428). s. 125(3.1) reduces
  the business limit "under subsection (2), (3) or (4)" by what it assigns; (5)(b) prorates "its business limit for the
  year determined without reference to this paragraph", what (3.1) leaves; and s. 125(5.1)'s A is "the amount that
  would, but for this subsection, be the corporation's business limit for the particular taxation year": that limit,
  less the assignment, by the days, which the grinds then take from. Settled by an independent reading, and CRA's Budget
  2018 Q&A on the small business deduction says it the same way (the limit "is reduced by any portion that the CCPC
  assigns to another corporation. The CCPC's remaining business limit is then further reduced"). The form's lines are
  written from the Act's figures: line 410 the form's (the limit by the days, before the assignment); A a working
  figure, (the limit less line 515) × the days / 365, unrounded; E and G (line 422's) on A, each at the dollar, worked
  from the limit in one pro rata with the days so A is never held at the working scale first (a 184-day year, a first
  year's $31,250, line 417 $50,073: G is exactly $11.50, $12; A at ten decimals made it $11.4999…, $11); line 426 line
  410 less 422, as the form has it; line 428 A less 422, at the dollar, nil at least, so line 428 is the Act's limit
  ($500,000, half ground, $100,000 assigned: $200,000, the form's order $150,000; a 182-day year, $100,000 assigned:
  $199,452, the form's order $149,315). Where the form and the Act part: the T2's note 9 says "The amount on line 515
  cannot be greater than the amount on line 426"; the Act caps what may be assigned at the limit under (2), (3) or (4)
  (s. 125(3.2): "all or any portion of its business limit under subsection (2), (3) or (4)"), before the days and the
  grinds, so line 515 may pass line 426 and the Act binds: the request refuses an assignment past the limit under (2) or
  (3) alone. A later taxation year ending in the calendar year (s. 125(5)(a)) takes each year's assignment off its own
  limit before the lesser is taken (Readings, A second taxation year ending in the calendar year). Ontario's s.
  31(5.4)(b) prorates, (5.5.1) grinds, and (5.6) reduces its limit "under subsection (5.5) or (5.5.1)" by the assignment
  after both, in terms: Schedule 500's 2G = 2C − 2E − 2F, as the form has it.

- Reg. 5301(6)(c) complete months: counted from the parent's `taxYearStart` (consistent with s. 157(1)(a) instalment
  months and T7B-CORP), not named calendar months.

- **A second taxation year ending in the calendar year** (s. 249(1.1); a short year after a year end: a wind-up's, a
  first year's). A request holds one year a corporation; a second one ending in the same calendar year is a request of
  its own for the same `year`, its last year (the `opening`'s) having ended in that calendar year, which the calculator
  reads from its dates (an opening, and `taxYearStart` after January 1 of `year`).

  - s. 125(5)(a) gives "each taxation year ending in the calendar year in which it is associated with the other
    corporation that ends after the first such taxation year" the lesser of "its business limit determined under
    subsection 125(3) or 125(4) for the first such taxation year" and for the particular year, "subject to the
    application of paragraph 125(5)(b)". The limit under (3) is $500,000 by the agreement's percentage, so the first
    year's figure is its Schedule 23 column 6, before its days and before (5.1), and the days are applied to the lesser
    (T4012's Schedule 23 example: $100,000 and $90,000, the second year $90,000 × 184/365). "The first such" year is the
    first in which it was associated with that corporation, so the request gives the figure (`firstYearBusinessLimit`)
    only where there is one, and only on an associated corporation; a third year reads the first's too. Whether the two
    years' associates are the same corporation is the requester's fact: the field given says so.
  - With an assignment (s. 125(3.1), (3.2)), the order is the Act's, settled by two independent readings (2026-12-11):
    (5)(a)'s (i) and (ii) are each "its business limit determined under subsection 125(3) or 125(4)", the agreement's
    figure for its year, which (3) itself determines; (3.1) reduces "the business limit for the year of a corporation
    under subsection (2), (3) or (4)" (that figure is its input, not its output), and (3.2)'s "its business limit under
    subsection (2), (3) or (4)", of which it assigns, must be the figure before the reduction or it is circular. (5) is
    "Notwithstanding subsections (2), (3) and (4)", not (3.1), so (3.1) still reduces the limit (5)(a) gives, and (5)(b)
    prorates the limit "determined without reference to this paragraph", last. So A (s. 125(5.1)) is the lesser of the
    two years' column 6, less this year's line 515, by the days; what the first year assigned never reaches the later
    year (the request has no field for it). Two years ending in 2026, the first allocated $300,000 and assigning
    $100,000, the second (200 days) allocated $400,000 and assigning $150,000: A = ($300,000 − $150,000) × 200/365 =
    $82,191.78. The alternative not taken, each year's limit reduced by its own assignment before the lesser ($200,000 ×
    200/365 = $109,589.04), reads (5)(a)'s limits "under subsection 125(3)" as (3.1)'s output, which (3.2) can't (it
    assigns of that limit) and (5)'s "notwithstanding" doesn't reach. Line 410 stays the form's (the lesser of the two
    column 6s, by the days, before the assignment), line 426 line 410 less line 422, line 428 A less line 422. An
    assignment past the lesser stands where (3.2) allows it (no more than this year's limit under (3),
    `AssignmentsWithinTheirConditions`): (3.1)'s "is reduced by" has no floor, and (5.1) gives "the amount, if any, by
    which" the rest exceeds the grind, so line 428 is nil. The agreement's policies work the same: a later year's share
    counts up to its first year's percentage, less what it assigns. Ontario's words give its own order: (5.4)(a) the
    lesser of its two limits under (5.1), (b) the days, (5.5.1) the grind, and (5.6) the assignment off "the Ontario
    business limit ... under subsection (5.5) or (5.5.1)", after both: in the example 2C $164,384, 2G $14,384, where the
    federal A is $82,191.78.
  - s. 125(5.1)(b)'s E is the adjusted aggregate investment income "for each taxation year ... that ended in the
    preceding calendar year": every such year's, so a year after two that ended in one calendar year adds both
    (`opening.adjustedAggregateInvestmentIncome` and `opening.earlierYearsAdjustedAggregateInvestmentIncome`), and a
    second year ending in the calendar year reads none of its last year's (it ended in this calendar year) but those of
    the one before (`opening.precedingCalendarYear.adjustedAggregateInvestmentIncome`). (a)(iii)'s taxable capital, for
    an associated corporation, is "for its last taxation year that ended in the preceding calendar year"
    (`opening.precedingCalendarYear.taxableCapital` for a second year); alone, (i) reads "the preceding taxation year",
    the opening's whichever calendar year it ended in. s. 248(1) "balance-due day" (d)(i)(C)(II) reads an associated
    group's "last taxation years that ended in the last calendar year": a second year's from
    `opening.precedingCalendarYear` (its `taxableIncome` and `businessLimit`), where (I), alone, reads the preceding
    taxation year. s. 157(1.3) and (1.4) read the preceding taxation year, the opening's.
  - `opening.precedingCalendarYear` is required on such a year and refused on any other (`LaterYearInTheCalendarYear`),
    so a second year never reads its last year's figures as the preceding calendar year's without being told.
  - `nextYearBusinessLimit` takes next year to end in the next calendar year: after a second year it adds the earlier
    years' adjusted aggregate investment income that ended in this one, which `nextOpening` carries
    (`earlierYearsAdjustedAggregateInvestmentIncome`). After a first year that a second one follows in the same calendar
    year, it is not that second year's limit (which the preceding calendar year grinds).
  - The agreement's policies give a second year no more than its first year's percentage of the limit:
    `LARGEST_INCOME_FIRST` counts its income up to what that percentage covers and gives it no more, what no member can
    take left unassigned (s. 125(3)(a) asks only that the total not exceed 100%); `LEAST_TAX`'s figure counts a
    percentage past it as that percentage.

## Conventions

- **Pure vs. electing calculator**: `DefaultCorporateTaxCalculator` requires all arising elections (`Elected`) and
  chooses none. `ElectingCorporateTaxCalculator` (used by endpoints, tools, and projection) fills omitted elections
  according to `policy` (recording each in `elections[]`) in nested order:

  - `policy.businessLimitAgreement` (`LEAST_TAX`, the default; or `LARGEST_INCOME_FIRST`), for an associated group none
    of whose members gives `businessLimitShare`. What the agreement can leave the members first, either way: 100% less
    the outside associates' given `businessLimitShare` (s. 125(3)(a), "does not exceed 100%"; none left at 100% or
    more), a named group of one included; their share left out reads by who gives the members' percentages: where the
    members give their own (the pure calculator, or a request that gives them), the request's percentages are taken as
    the agreement's, the outside associates assigned none, so their share counts as none in s. 125(3)(a)'s total; where
    the policy chooses the members' percentages, the request doesn't know what the agreement assigns the others (which
    isn't the same as 0%), so no agreement can be filed for the members and each gets nil, as with a named group of one
    without them (s. 125(2)). Chosen because the request gives all the agreement the members don't choose: what the
    others take is a fact the law asks for (Schedule 23's column 5 for them), and what's left is the members' to
    allocate; filing nil wherever outside associates exist would leave the limit unused for a corporation associated in
    its own year alone with one whose limit isn't drawn on (the fiscal years design's one-sided association: given at
    0%); treating a share left out as 0% would give the members the whole limit on an agreement the request doesn't
    know. Ontario's limit (TA 2007 s. 31(5.1)) is allocated by the same percentages. Either policy gives a member
    assigning part of its limit at least the percentage its assignments need (line 515 over the limit, at column 5's
    precision, rounded up: s. 125(3.2) assigns of the limit under (3)), so no assignment passes its limit and nothing is
    trimmed: `LEAST_TAX` searches above the floors, `LARGEST_INCOME_FIRST` raises a member below its floor to it and
    takes what that adds back from the others past their own, the smallest business income first. Where the floors and
    the outside associates' given percentage pass 100%, or there are outside associates whose percentage isn't given (or
    a named group of one without them), no agreement makes the assignments valid, and the request is refused at each
    assigning member's `businessLimitAssignments` (s. 125(3)).

    - `LEAST_TAX` (the owner, 2026-12-10, F13): an objective, the group's tax made least as the law works it on the
      unrounded limits, ties to the agreement `LARGEST_INCOME_FIRST` files; no band. What it makes greatest is its
      figure (`LeastTaxAgreement.saving`), the tax the agreement takes off before any line is written in whole dollars;
      the year's net tax of the request as filed (`netTax`: the T2's total less the dividend refund, with Part III) is
      the check that keeps it never worse than `LARGEST_INCOME_FIRST`'s (below), not what it searches: two agreements
      with the same figure (the limit moved between members gaining alike) can file net taxes a few dollars apart, the
      lines' rounding (lines 430 and 638 and the province's small business deduction, each under $0.50 a member), and
      the choice doesn't chase that. Refundable taxes count as paid, and what follows the year outside it isn't weighed:
      the RDTOH they add, GRIP (s. 89(1): each dollar of small business income lowers the year's addition) and the
      shareholders' tax on the dividends. The figure: a member's percentage feeds line 428 (s. 125(3)(a), (5)(b), (5.1))
      and the province's limit as its Act works it (Ontario's ground by taxable capital alone, s. 31(5.5.1)), each the
      percentage's share of the limit on 100% less what it assigns; each dollar of small business income up to either
      takes off the federal small business deduction's rate less the general rate reduction's (the dollar leaves
      full-rate taxable income, s. 123.4), and the province's own worth (`ProvincialCorporateTax.smallBusinessWorth`;
      Ontario's rates by their days, s. 31(4)), a member's business income being non-PSB operating business income plus
      SBD-eligible `s. 129(6)` `D` from `fromAssociatedCorporations`. A member's saving rises at both worths until the
      larger limit covers its income, then at the smaller's alone, then not at all, and members don't touch each other's
      limits (a province's limit is linear in the percentage, `ProvincialCorporateTax.businessLimit`), so the most is
      found without a search (`LeastTaxAgreement`): column 5's steps (a hundredth of a percent) of greatest gain first,
      the member the budget runs out on taking the rest (else the largest income). The tie, as built: that construction
      is filed only where its figure is strictly more than `LARGEST_INCOME_FIRST`'s agreement's, worked the same way
      (exact on the unrounded limits: a share of a limit on 100% capped at a cent income, times a worth; a preference by
      less than the lines' whole-dollar rounding still has to pass the next check), and the net tax as filed (every
      other election chosen for it) is strictly less too; else `LARGEST_INCOME_FIRST`'s is filed, percentage for
      percentage. The check sums every corporation in the request; where several groups' agreements differ, each is
      tried in turn, those before it as settled. Why the tie: where several agreements reach the most saving (the limit
      to members gaining alike, as members in the same short year whose limits the old rule works on the full year's; or
      to none gaining, no member with business income), the construction's differs from the old rule's while saving
      nothing, and filing it only moves tax from one member to another, at a death from one estate to another; so every
      group the old rule already served best files what it did, and only groups it served worse move. Why the check on
      the tax as filed: the figure reads business income as small business income up to the limits, where a member's
      line 405 (its taxable income less what the foreign tax credit's (b) takes: losses claimed, gifts) can cap line 400
      lower, and the construction's figure can then exceed the old rule's while its tax doesn't fall. Its cost: the
      electing calculator's run again for each group whose agreements differ, none where they agree. So where the
      investment income grind reaches the federal limit and not Ontario's, each member is first covered on Ontario's
      limit, then on line 428 (`LeastTaxAgreementTest`'s outside share given: 50% and 20% where `LARGEST_INCOME_FIRST`
      files 62.5% and 7.5%, $5,503 less). Where it can be less than the least, by what the figure leaves out:

      - A member capped by line 405: the check keeps the old rule's where the construction's tax isn't less, never a
        third agreement.
      - A member whose taxable income less its small business income is below its aggregate investment income (losses or
        gifts claimed): s. 123.3 charges the additional refundable tax (10 2/3%) on the lesser of the two (`T2PartI`),
        so each dollar of small business income past that point also takes 10 2/3% off and none off the general rate
        reduction (no full-rate income is left): it is worth the small business deduction's 19% and the refundable 10
        2/3%, about 29 2/3% federally, not 6%. The figure understates that member, and its saving is then convex there,
        so a member gaining more past a point can be given less than the least needs; the check, comparing two
        candidates, can't find the better one. Not modelled in the figure since the point is its taxable income as
        filed, which reads the loss and gift claims chosen after the agreement (`policy.lossAndGiftClaims`): the
        agreement would have to be searched with them (below).
      - The lines' whole-dollar rounding (a limit's grind written half up can leave a dollar of income uncovered at the
        step the construction takes; agreements covering the same at each worth differ by the deductions' rounding,
        under $1 a line a member).

      The alternatives: a search over the percentages with the electing calculator (every agreement's tax as filed, its
      claims chosen for it, at a run per tried agreement per group-year), not taken (confirmed by the owner) since the
      construction is least wherever its figure is the tax; ties to the largest business income (the construction's own
      order), not taken since it moved the limit between members, and tax between estates, with nothing saved; keeping
      `LARGEST_INCOME_FIRST` the default (the owner chose the objective).

    - `LARGEST_INCOME_FIRST`: a stated rule, a priority (docs/api.md, Policy names): the group's limit after the grinds
      to the largest business income first, each no more than its own, in Schedule 23's 2-decimal percentages
      (`zz9.99%`, rounding down when the limit binds and up otherwise), the largest taking the rest; it covers each
      member's income on line 428, the most line 400 can reach, and promises the order, not the least tax (where the
      investment income grind reaches line 428 alone, it gives the first member Ontario room another could use).
      Unassociated provincial `businessLimit` caps add SBD-eligible `s. 129(6)` `D` to Schedule 1 business income, while
      Schedule 500 `smallBusinessIncome` caps at `T2Schedule7.activeBusinessIncome`.

  - `policy.lossAndGiftClaims` (`MOST_THE_YEAR_CAN_USE`): claims s. 112 dividends, then net capital losses, then
    charitable gifts (5-year expiry), then non-capital losses (20-year expiry, oldest first). Undated opening
    non-capital losses default to prior year. Each claim is read up to the income of the year as filed with every other
    corporation's claims chosen: a payer's claims move its dividend refund, so the Part IV in respect of its dividend
    (s. 186(1)(b)) and what s. 55(2) leaves of it a dividend, so where a corporation receives one with safe income
    given, the claims are read again from the filing with them chosen until they hold.

  - `policy.foreignTaxCredit` (`MOST_THE_TAX_CAN_USE`): claims the largest whole dollar up to Schedule 21 column 1I that
    fits within Part I tax room (preserving refundable Part I tax and leaving excess for s. 20(12)). Ontario's credit
    (TA 2007 s. 34(2), Schedule 5 line 408) reads allowable federal credit regardless of claim.

  - `policy.foreignTaxDeduction` (`CREDIT_FIRST`): deducts uncovered foreign tax under s. 20(12) floored to the dollar
    unless doing so raises total Part I tax.

  - `policy.bumpDesignation` (`IN_FULL`): designates the maximum s. 88(1)(d) bump, bottom-up.

  - `policy.capitalDividend` (`UP_TO_THE_ACCOUNT`), `policy.eligibleDesignation` (`UP_TO_THE_POOL`),
    `policy.separateDividend` (`NOT_ELECTED`): splits wind-up deemed dividends bottom-up up to CDA, then GRIP, then
    non-eligible, with no s. 184(3) election.

  - `policy.windUpPayout` (`MOST_TO_HOLDERS`): settles payout iteratively to the cent (docs/model/conventions.md, Solved
    amounts) — preferring payouts that keep an explicit capital dividend election whole, then the largest payout across
    whole-dollar refund steps (each corporation in turn, subsidiaries first, a larger payout kept where the corporations
    it is wound up into, settled again on it, pay no less, each its payout less what it's short of the debts it owes on
    its winding-up, their own tried past in their turn), resolving 2-cycles to the highest payable cent under OBCA s.
    38(3) (where the corporations it is wound up into cycle with it, the first to cycle searched so and the rest settled
    again on it) and warning `WIND_UP_NOT_SETTLED` if unsettled.

  - `policy.carryBack` (`MOST_TAX_A_DOLLAR_FIRST`): carries back net capital losses then non-capital losses to the
    preceding year returning the most net tax per dollar (ties to earliest year).

  - `policy.instalmentFrequency` (`QUARTERLY_WHERE_IT_QUALIFIES`), `policy.instalmentOption` (`FIRST_INSTALMENT_BASE`),
    `policy.provincialInstalmentOption` (`AS_THE_FEDERAL`), and `lossesToPrecedingYear` (`ELECTED`).

- **The payout of a subsidiary distributing to its parent on the winding-up** (s. 88(1); no s. 84(2) dividend and no
  refund, s. 88(1)(d.1)) is all it has after the year's tax, which reads the payout: the others' part of shares
  distributed in kind is disposed of at its value (s. 69(5)(a)), split from a whole the payout is in, so their gain
  turns a cent with it and Schedule 1 line 401 and taxable income, in whole dollars (Rounding), a dollar. Where the
  rounds alternate between two payouts, only the smaller can be paid (the larger is more than the year at it leaves) and
  it is taken. Where payouts a dollar apart each pay exactly what the year at them leaves, the law takes any of them;
  the convention takes the smallest: once the rounds settle, each such subsidiary in turn pays a dollar less, up to
  three dollars, while the year at it still leaves every payout as it is. Chosen so a payout the rounds reach from above
  and one they reach from below are the same, as the alternating case has it; the alternative, the largest (holders
  receiving the most, as `policy.windUpPayout` prefers where the directors choose), was not taken because no one chooses
  this payout: it is whatever the year leaves.

- **Wind-up defaults**: omitted `remainingProperty` defaults to classes without a redemption value (or the sole issued
  class); omitted `shareholdings` on a subsidiary defaults to one voting class matching `payoutShare` (or all listed
  classes voting at payout values). Cash and in-kind `sharesDistributed` share one unified split by class rights.

- **Distribution timing**: `distributionDate` and `firstAssetReceivedDate` are treated as end-of-day (consistent with
  T7B-CORP Appendix 2), so same-day instalments precede the distribution and the month ending that day is complete.

- **A trust's designated dividend "at that time" (s. 186(4))**: s. 104(19) deems the dividend received "in the
  taxpayer's taxation year in which the particular taxation year ends", with no day; the connection is taken on the day
  the trust paid it out (the day it received it, as the plan pays out), the payer's shareholdings as of that day. A
  convention, the owner's: the dividend is the trust's receipt, and the payer's shareholdings that day are those that
  paid it. The alternatives were the trust's year end (the day s. 104(13)(a) takes the amount as payable in its year) or
  the corporation's own year end, either reading shareholdings that may not be the ones the dividend was paid on.

- **A year's start where it isn't given**: the request has a year's last day (T2 line 061) and, where given, its first
  (line 060, and the opening's `taxYearStart` for last year), no recurring month and day of its own. Where a start is
  left out, the year is a full year back from its end, a month's last day staying its last (`TaxYear.sameDayIn`): right
  for every year end but February 28 next to a February 29, where a corporation whose years end on the 28th is read as
  ending on February's last day (its year ending February 28, 2029 taken to start March 1, 2028, not February 29). Such
  a corporation gives both starts. The projection gives each year's start and carries it into the next year's opening
  (`nextOpening`); only a plan's own opening reads the inference where its `taxYearStart` is left out.

- **Substantially all (Reg. 5301(6))**: ≥ 90% by value distributed to the parent (Folio S4-F8-C1 ¶1.15).

## Rounding

- Follows docs/model/conventions.md, A form's precision and Splitting an amount at the cent: all T2, Schedule 1–89, and
  Schedule 500 amount lines are written in whole dollars, half up, and subsequent lines read the written figures.
  Intermediate calculations (refundable Part I components, Ontario split-rate bands, instalment bases, group business
  limit before allocation, meals net income) are `WorkingMoney` rounded once at the line.
- Cent-level figures: CDA and T2054 (lines 100, 110, 2A, Part III line 375), `netTax`, T2 page 9 payments and credits
  (instalments, line 840 `instalmentsPaid`, line 890 `totalCredits`, and `Balance`, annotated `Precision.CENTS`, while
  lines 770 and 784 remain whole dollars), `dividendsToRecoverRdtoh`, and wind-up holder/class splits (largest
  remainder, outside/unlisted shares losing ties). `windUp.dividendRefund` is floored at nil when whole-dollar line
  465/460 rounding would otherwise make an eligible payout's marginal refund negative.

## Indexing and years

- First stored year: 2026 (`tax/corporate/2026/`); earlier years are refused (`FromFirstStoredYear`), and future years
  reuse the latest stored tables (corporate limits, grinds, and rates are not indexed by statute; Ontario's SBD rate
  change on July 1, 2026 is weighted by days in 2026 and applies in full from 2027). Stress-case `lawChanges`
  (projection-only) can override the capital gains inclusion rate from a year's January 1.
- **A stress case's inclusion change inside a taxation year** (a planner's convention, not the law's: the change is the
  stress case's own). Each gain and loss is rated on the day the CDA takes it: a CDA day's gains and a s. 55(2)(c) gain
  on their own days, the rest on the year's last day. Those with no day of their own are a capital gains dividend (box
  18: s. 131(1)(b) deems it a gain "in the taxation year ... in which the dividend was received", no day), the
  winding-up's own dispositions (taken at the year end, as the CDA takes them) and the gains no CDA day names. Schedule
  6's R and the allowable capital loss rate what was realized before the change at the law's rate and the rest at the
  change's, a loss in one part offsetting the gain in the other first, the net at the gain's rate (`T2Schedule6.rated`);
  Schedule 7's adjusted gains (line 745's) the same without the active assets' gains (s. 125(7)), which the request
  doesn't date apart from the day's other gains: they're taken as realized first, out of the part before the change
  where it has their sign (a gain out of a gain, a loss out of a loss), up to it (`ratedWithoutActiveAssets`), so an
  active asset's $100 gain before the change and a passive $100 after it leave the passive $100 at the change's rate.
  The CDA by day. A year a change doesn't fall inside, every December 31 year among them, takes one rate.
- **The year's inclusion rate where a stress case's change falls inside it** (the owner's decision, 2026-12-10; a stress
  case's convention, as the rule above). The year has one rate, s. 38(a)'s fraction for it, as the 2000 transitional
  year's s. 38(a) fraction and Schedule 6 had (`T2Schedule6.yearsRate`): P (line 890 less line 895) as `rated` rates it,
  over P. A net gain's is R before its rounding to the dollar over the net gain, a net loss's the allowable loss before
  its rounding to the cent over the net loss, each exact and kept at a rate's 16 places; where P's parts on both sides
  of the change aren't both of its sign it's the one rate `rated` used (the law's or the change's), and at a nil P,
  which converts nothing this year and leaves no loss to carry, the rate in force at the year's last day. Schedule 4
  reads it (line 225 to 332, what's applied in full, the carry-back asked, the year's own net capital loss, and B of s.
  111(1.1)(a), "the fraction that would be used for the particular year under section 38"), and the response's
  `capitalGainsInclusionRate` writes it. The year's own loss carried forward is kept at it: the return names its loss
  year's rate beside the balance (`netCapitalLossInclusionRates`, never in JSON, as the change isn't) and next year's
  opening carries it, so a later year's claim converts it by C, "the fraction required to be used under section 38 ...
  for the loss year", at the rate the year was filed at; a loss year not named is at the rate in force for its year. A
  loss carried back is kept at its year's rate too: lines 951 to 953 in full convert to the net loss at the loss year's
  own rate (and a net loss given to its line in full at it), and the earlier year reassessed has it named beside the
  balance carried back to it (`netCapitalLossCarriedBackInclusionRates`, never in JSON), so its claim converts it by A ×
  B/C with C the loss year's as filed and B its own: the loss in full at the earlier year's rate. A request's carry-back
  is worked at the rate in force for the loss year by its year first; where the year files another (a change inside it),
  the preceding years are reassessed again at that one, a second working of the year that only a stress case's straddled
  year with a capital carry-back costs (what the reassessment brings the year, its opening RDTOH, Schedule 53's rows and
  a wind-up's cash, doesn't move its gains, so the rate it files then is the same). One thing can: a subsidiary's s.
  88(1) wind-up distributing the cash the carry-back refunds moves the parent's gain on its shares, so its blended rate;
  that is worked a third time, and where the third working still files another rate, it stands, the loss carried back at
  the rate it used, with the warning `LOSS_YEAR_RATE_NOT_SETTLED` on each loss year whose rate didn't settle (the amount
  its net capital loss still moved), a solver's miss leaving the books approximate as the wind-up's and the refund
  kept's rounds do, rather than a refusal no stress case could fix. The search for a carry-back reads the rate from the
  year without one. The projection's own carry-back (`CorporateReworks`) names the loss year's blended rate on the
  carried-back balance whenever it differs from the law's rate for that calendar year. The alternatives were (b) the
  year end's rate kept with the rate before the change a field beside it, and (c) the year end's rate for all of these,
  documented.
- Instalment, balance-due, and filing dates carry both statutory `dueDate` and federal holiday-adjusted `paymentDate`
  (Interpretation Act s. 26; docs/model/conventions.md, Dates and the calendar).
- The filing day departs from CRA's guide for a year ending on a month's last day. s. 150(1)(a) has the return "within
  six months after the end of the year", and Interpretation Act s. 28(c) ends a period of months on "the day that has
  the same calendar number as the specified day", so a June 30 year files by December 30 and the engine has it so. The
  T4012 (2025, When to file your return) gives the sixth month's last day where the year ends on a month's last day
  (June 30 to December 31). The balance-due day (s. 248(1): "two months after the end of the year", three where it
  qualifies) is read the same way, June 30 to August 30 or September 30; neither the T4012 nor the T7B-CORP states a
  month's-last-day rule for it, and the T7B-CORP's only example (December 31 to February 28) agrees with s. 28.

## In the projection

- `CorporateTaxRequests` files all active corporations together each year (bypassing endpoint normalization), supplying
  associated groups and non-arm's-length sets from `association`, prior-year `nextOpening` (adjusted for carry-back
  reassessments and balance sheets), T5 boxes 13/18 on `t5Slips[]`, Schedule 6 parts from `capital-property`, CDA days,
  and closing `windUp` requests (docs/model/corporations.md, docs/model/association.md).
- Balance-sheet settling (`OpenCorporateYear.settleBalanceSheet`) includes dry-run carry-back refunds when current-year
  taxable capital drives the business-limit grind (s. 125(5.1)(a)(ii)) or small-CCPC quarterly status (s. 157(1.2)(b)).
  Share values for s. 186(4)(b) connection come from prior year-end wind-up values (`YearEndValues`, or opening in year
  1).
- Unmodelled plan fields (CCA, tax provision, rents, PSB, s. 125(3.2) assignments, artificial designations) are omitted
  and default to nil; `CorporateReworks` applies carry-back reassessments directly from `precedingYears[]`.
- A plan corporation may specify any fiscal year end (`Corporation.taxYearEnd`, T2 lines 060 and 061; defaulting to
  December 31); when a closing ends a second taxation year in the same calendar year, the earlier year is nested in
  `CorporateYear.earlierYear` and each taxation year files its own T2 request (docs/model/corporations.md).

## Verification

- Meets docs/model/README.md, How each calculator is verified.
- Published examples (`CorporateTaxPublishedExamplesTest`, `src/test/resources/published/corporate-tax/`): CRA Budget
  2018 passive-income examples, Finance Budget 2018 and June 2006 explanatory notes (ss. 125(5.1), 129(1), 129(4.2),
  89(1)), Folio S3-F2-C1 Examples 3–4, T4012's Schedule 23 example (Corp A's two tax years ending in 2025, s. 125(5)),
  and T7B-CORP 2025 (including Appendix 2 and Corporation C with `sourceDeparts` on partial quarters; Appendix 3 s. 85
  rollover is out of scope; instalment interest and penalties are verified in `CorporateInstalmentInterestTest`).
- `CorporateTaxComparisonTest` verifies exact agreement on all pure-path fields and validation refusals against
  `corporate.tax.specification` (20,000 cases); `ElectingCorporateTaxCalculatorTest`, property suites, hand-worked
  suites and `IntegrationVerificationTest` cover elections, invariants, and integrated rates.
- Worked examples, only what the model can't see (docs/testing.md, Scenarios): `CorporateTaxWorkedExamplesTest`, next
  year's business limit (`nextYearBusinessLimit`, on no line of this year's return) by next year's group and by this
  year's taxable capital; `PassiveIncomeWorkedExamplesTest`, the passive income planner (CRA's Example 1 as its levels,
  the taxable capital grind beside the passive one, the cost after personal tax). A hand check of a rule inside the
  model's comparison isn't kept beside it. `CorporateTaxValidationRefusalsTest` and `PassiveIncomeWorkedExamplesTest`
  hold the calculator and planner to their validation refusals on requests built in Java, and each endpoint keeps one
  `invalid-*` scenario for the 400 error-response shape.
- Wire contracts (`scenarios/corporate-tax/wire-contract*`, `scenarios/passive-income/wire-contract*`): full responses
  kept for the response as Jackson writes it, one for each list and shape the first doesn't give, their figures the
  model's and the worked examples'.
