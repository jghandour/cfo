# Personal tax

## Scope

- A year before the first stored table (2025) is refused, on `year` (docs/model/conventions.md, Published and projected
  years).
- Federal and Ontario rules; a taxpayer's province is their residence on December 31 (`residences`, ITA s. 120(1), Reg.
  2601; defaulting to spouse's at start, else Ontario with `PROVINCE_ASSUMED` if another province is present).
- Dependant Canadian residence for eligible dependant and caregiver credits (ss. 118(1)(b)(ii)(A), 118(6)(b)) is assumed
  met.
- Not covered: docs/model/README.md, Scope (leaving Canada, non-couple sharing of an infirm adult dependant, employment
  expense, moving expense, and disability support form sub-limits, child care sub-limits beyond the under-18 disability
  supplement reduction, adoption division, Canada training credit, married student tuition transfer to parent,
  farmer/fisher single instalment, lifetime capital gains exemption s. 110.6, opening non-pooled gifts, and adoption
  claims in the projection).

## Sources

- Income Tax Act (current to 2026-10-19) and Regulations; S.C. 2026, c. 2 (14.5% for 2025, 14% from 2026); Ontario
  Taxation Act, 2007 (current to 2026-07-01); Interpretation Act s. 26; Canada–United States Tax Convention Art.
  XVIII(3) and (5) as the 1995 Protocol replaced them (stored in `src/test/resources/law/`). CRA's line 25600 page (page
  modified 2026-01-20, read 2026-12-05, not stored: canada.ca refuses the download).
- CRA T1 and Schedules 1, 2, 3, 6, 7, 9, 11; ON428 and worksheet; ON479 and ON479-A; T1A, T691, T778, T1032, T1206,
  T2036, T2209, T1-OVP, T4011, T4037, T4040, RC4064, RC4065, Folio S1-F3-C1, CRA indexation page, and Statistics Canada
  Canada/Ontario CPI series (stored in `src/test/resources/forms/`).
- Reference data: `reference/tax/personal/<year>/federal.json` and `on.json`, `reference/holidays/federal.json`.

## How it works

### Income, deductions, and split income

- **Dividends and slips**: Entered per payer on `t5Slips` (boxes 24/10) and `t3Slips` (boxes 49/23, ss. 104(19), 75(2)).
  Each slip computes its own gross-up and s. 121 credit; T1 lines 12000/12010 and 40425 sum the written slip boxes (less
  split-income credits).

- **Split income (TOSI, s. 120.4)**: `splitEligibleDividends`, `splitNonEligibleDividends`, and `splitOtherIncome`
  (undesignated T3 box 26 dividends within line 13000) are taxed at top rate on T1206 and deducted from net income under
  s. 20(1)(ww). Credits with explicit add-back rules (s. 118(1) via s. 118(4)(a.2), age amount s. 118(2), Ontario s. 8
  para. 6 and s. 9(8), OAS recovery s. 180.2, CWB, CARE, LIFT) read income *without* the s. 20(1)(ww) deduction (even
  where CRA worksheets start from line 23600); medical and donation thresholds read net income.

- **The deduction lines (T1 Steps 3 to 5)**: line 23200 ("Other deductions", `otherDeductions`) is the total of its
  parts, each a field by its provision: the split income (s. 20(1)(ww)), the foreign tax deducted (s. 20(11), (12)), a
  shareholder's loan repaid (s. 20(1)(j)) and the estate's terminal loss of a source with no income on the return (s.
  164(6)(d)), which no source's line on the final return has (CRA has it reported on the statement of the source, which
  the request doesn't model; the rental property's is in line 12600, Losses the estate transfers; line 23200 is where
  the T1 takes "the allowable amounts not deducted anywhere else"); each left out where nil, the total too. Lines 21200
  and 22000 are written; lines 23300, 25700 and 40400, which the T1 adds and doesn't name, are fields named for their
  figure with the form's instruction as the annotation's name (`netIncomeDeductions`, "Add lines 35 to 52";
  `taxableIncomeDeductions`, "Add lines 58 to 67"; `federalTaxWithSplitIncome`, "Line 119 plus line 120"), with line
  23400 (`netIncomeBeforeAdjustments`) and line 41700 (`federalTaxAfterCredits`, "Line 134 minus line 138"). Line 40600
  (`federalTax`) is worked forward from line 42900 less line 40500 (no surtax, recapture or logging credit is drawn);
  line 41700 is it less lines 41000 to 41600 (none drawn), or where the minimum tax applies T691 Part 6 line 14, which
  the form enters on line 41700 in its place.

- **Union, professional or like dues (line 21200, s. 8(1)(i))**: `unionDues`, as deducted (less what is reimbursed or
  reimbursable and what s. 8(5) excludes), comes off employment income as its own source, so dues past it are an
  employment loss (s. 3(d), s. 111(8) E(a)); half is added back for minimum tax (T691). The projection gives the year's
  T4 box 44 from its pays, nil while a plan's employment states no dues.

- **Employment expenses (line 22900, s. 8)**: `employmentExpenses` is deducted in full as certified;
  `commissionEmployeeExpenses` (s. 8(1)(f), T691 line 70) are excluded from the 50% AMT add-back (s. 127.52(1)(j)(i)).

- **Disability supports deduction (line 21500, s. 64)** and **Moving expenses (line 21900, s. 62(1))**:
  `disabilitySupportsDeduction` and `movingExpenses` are entered as computed on Forms T929 and T1-M, deducted in full
  from net income (Subdivision e: neither creates a s. 111(8) non-capital loss), and 50% added back on T691 lines 55 and
  56 for minimum tax (s. 127.52(1)(j)(iv), (vi)).

- **Carrying charges (line 22100, ss. 20(1)(c), (bb))**: Interest and investment counsel fees on non-registered accounts
  deduct from holders' net income by share.

- **Child care expenses (line 21400, s. 63)**: Deducted on the lower-income supporting person's return up to 2/3 of
  earned income (salaries + CPP disability) and annual per-child limits (`$11,000` disabled, `$8,000` under 7, `$5,000`
  otherwise), or on the higher income for `weeksSupportingPersonUnavailable` (s. 63(2) C(i)); equal incomes follow
  `childCareElectedHigherIncomeId` (s. 63(2.1)). s. 63(2)/(2.1) apply only between `supportingPersons` (resided together
  in the year and within 60 days after year-end, s. 63(3); excludes deceased or un-reunited separated spouses, who each
  deduct only what they paid). The child care expense included in computing a child's under-18 disability supplement
  reduction (s. 118.3(1) C(a)(ii)(A), Ontario s. 9(12) M(a)) is capped at the actual s. 63 deduction allowed (line
  21400); where a capped s. 63 deduction covers payments for multiple eligible children, the deduction is allocated
  pro-rata across children by their eligible payments (largest-remainder cent rounding), and combined with under-18
  medical care/supervision expenses dollar for dollar past threshold.

- **U.S. social security benefits (Canada–U.S. Tax Convention Art. XVIII(5)(a); line 11500; line 25600, ss.
  110(1)(f)(i), (h))**: `usSocialSecurityBenefits` is "taxable in Canada as though it were a benefit under the Canada
  Pension Plan, except that 15 per cent ... shall be exempt". On line 11500, as CRA has it reported, and in total and
  net income whole (the OAS recovery tax and every credit or benefit reading net income see all of it). Being taxed as a
  CPP benefit, it is not pension income for the pension income amount, nor eligible pension income for a split (s.
  118(8)(b); nor is it "pension income" under s. 118(7)(a)(i), and the convention's Art. XVIII(3) excludes a paragraph 5
  benefit from its own "pensions"), and not earned income for child care (s. 63(3)) or the RRSP (s. 146(1)): the engine
  counts it nowhere but line 11500. Line 25600 deducts the exempt 15% under s. 110(1)(f)(i) and, where
  `usSocialSecurityBenefitsSinceBefore1996` states s. 110(1)(h)(i)'s or (ii)'s conditions, 35% more under (h): both, 50%
  in all, as CRA's line 25600 page has it (neither paragraph excludes the other), each written to the cent. They come
  off after line 25000 and before the losses of other years; what (f) deducts past the income is part of the year's
  non-capital loss (s. 111(8) E(b)), as line 25000's is, what (h) does is not ((h) isn't listed), so a loss of other
  years claimed past the income left before (h) is the year's loss, what (h) takes of it none. Minimum tax keeps (f)'s
  15% deducted (s. 127.52(1)(h)(iii)) and adds (h)'s 35% back, not listed in s. 127.52(1)(h); T691 starts from line
  26000 and has no line for it, so the engine departs from the form there. The foreign tax credit's income (s.
  126(1)(b)(ii)(A)(III)) is less (f)'s 15%, not (h)'s; its foreign income is `foreignNonBusinessIncome`, the benefits
  not in it, though from U.S. sources, unless a state taxes them: the qualifying incomes are determined "without
  reference to ... any income or loss from a source in the country if any income of the taxpayer from the source would
  be tax-exempt income" (s. 126(9)(a)(iii)), and the benefits are tax-exempt income (s. 126(7): "because of a tax treaty
  with that country, entitled to an exemption from all income or profits taxes, imposed in that country, to which the
  treaty applies", and "no income or profits tax to which the treaty does not apply is imposed in any country other than
  Canada"). The convention makes them "taxable only in that other State" (Art. XVIII(5)), for a U.S. citizen too (Art.
  XXIX(3)(a) excepts paragraph 5 from the saving clause), so the U.S. federal income tax, the tax the treaty covers,
  takes none of them (and its own relief deems them to arise in Canada, Art. XXIV(3)(b)). CRA has it so (Folio S5-F2-C1
  ¶1.66: tax-exempt income "cannot be included in ... FNBI"; T2209 (2): net foreign non-business income less "your
  income that was, under a tax treaty ..., deductible as exempt from tax in Canada or in that country"), and Ontario's
  s. 21(2) E is the federal (b)(i) amount, so its credit leaves them out the same way. Condition (b) is a fact of each
  taxpayer: a U.S. state the treaty doesn't cover may tax them (a U.S. citizen keeping a state domicile). The person's
  `usSocialSecurityStateTaxPaid` is that tax, and `usSocialSecurityBenefitsStateTaxed` the portion of the benefits it
  was imposed on, each given with the other, the portion at most the benefits: facts the law asks that no form shows.
  "If any income from a source ... would be tax-exempt income but for the fact that a portion of the income is subject
  to an income or profits tax imposed by the government of a country other than Canada, the portion is deemed to be
  income from a separate source" (s. 126(6)(c); Ontario's credit too, TA 2007 s. 21(4) para. 1): that portion is
  qualifying income less (f)'s 15% of it ("without reference to ... any portion of income that was deductible under
  subparagraph 110(1)(f)(i)", s. 126(9)(a)(i); the Folio's ¶1.68), the rest of the benefits still tax-exempt and left
  out. The state's tax is non-business-income tax less the part "that can reasonably be regarded as relating to an
  amount that was deductible under subparagraph 110(1)(f)(i)" (s. 126(7) (i)): it falls on the taxed portion, 15% of
  which (f) deducts, read as falling on each dollar of it alike, so 15% of the tax, to the cent (the state's own rates
  aren't facts the request has). It is credited with the T5 tax, the two taken as one country's (docs/model/README.md,
  Scope: foreign non-business income from more than one country), federally and in Ontario (s. 21(2) C, and E through
  (b)(i)), and never deducted: ss. 20(11) and 20(12) are for income from property or a business, which the benefits
  aren't, so the s. 20(12) rule deducts what the credits leave only up to the T5 tax. Under minimum tax it counts only
  through s. 127.54(2)(a), the s. 126 credit: s. 127.54(1)'s "foreign taxes" and "foreign income" (b) take the
  "non-business-income taxes, as defined in subsection 126(7)" paid "to the governments of countries other than Canada",
  and that definition's words never reach a state's tax, which s. 126(6)(a) brings in "For the purposes of this section"
  alone (the Act names political subdivisions outside s. 126 where it means them: s. 152(4)(b)(iii), s. 161(6.1)(a)). So
  the state's tax is in neither, and the benefits aren't foreign income there. CRA's T691 Part 4 note (12) counts the
  tax "you paid to that country or to a political subdivision of that country", state taxes in it, as administrative
  practice; the engine follows the Act, departing from the form there. A plan has no such fact: the projection never
  sets it. No fact a request gives contradicts (h)'s: one stated without benefits deducts nothing.

### Credits, dependants, and spouse transfers

- **Lowest rate and 2025-2030 top-up**: Federal non-refundable credits use 14.5% (2025) and 14% (2026+, S.C. 2026, c.
  2). From 2025 to 2030, the top-up credit (s. 118(11), line 34990) adds 3.45% (2025) or 7.14% (2026+) of credits (and
  first-$200 donation credit) exceeding the lowest rate on the first bracket (`14.5% × $57,375 = $8,319.38` for 2025),
  keeping them at 15% (not allowed against AMT, s. 127.531).
- **Adoption (line 31300 / ON428 58330)** and **Home buyers' amount (line 31270, `$10,000` unindexed, no Ontario
  counterpart)**: Non-transferable credits reducing a spouse's tax before Schedule 2 transfers.
- **Tuition (line 32300, ss. 118.5, 118.61, 118.81; ON428 58560, s. 9(14))**: Federal `tuitionCarriedForward` is claimed
  first, then `eligibleTuitionFees`, up to tax after ss. 118-118.07, 118.3, 118.7 (including TOSI and s. 120.4(3)
  floor); unused amounts carry forward indefinitely (net of tuition claimed on any separate rights-or-things return). Up
  to `$5,000` of current-year fees less the student's own tax room may be transferred (`tuitionDesignated`) to a spouse
  (Schedule 2) or parent (`tuitionTransfersFromChildren`, line 32400; a married student's transfer to a parent under s.
  118.9 is out of scope — see `docs/model/README.md`, Scope). Ontario has no post-2017 tuition credit;
  `provincialTuitionCarriedForward` claims against basic Ontario tax before spouse transfers, medical, gifts, tax
  reduction, and LIFT (carrying forward unused balances net of any separate rights-or-things return claim). Under
  Taxation Act, 2007 s. 9(14.1)–(14.2), Ontario's unused tuition credit is nil for anyone not resident in Ontario on
  December 31, 2017 or at year-end: the CRA notice of assessment figure supplied as `provincialTuitionCarriedForward`
  already holds nil where the taxpayer was not resident in Ontario on December 31, 2017, and Ontario's rules run only
  for Ontario year-end residents.
- **Dependant types and credits**: `CHILD` (s. 252(1)), `PARENT_OR_GRANDPARENT`, `GRANDCHILD`, `BROTHER_OR_SISTER`
  (related, eligible for s. 118(1)(b)), and `NIECE_OR_NEPHEW`, `UNCLE_OR_AUNT` (caregiver at 18+ only). Under-18 child
  caregiver (s. 118(1)(b.1), line 30500) is `CHILD` only; infirm spouse adds s. 118(1)(a) C plus s. 118(1)(e) excess
  (line 30425; no Ontario counterpart); eligible dependant (line 30400 / ON428 58160) applies when unmarried/living
  apart at any time in the year (including December 31 deaths and mid-year unions, `unionDate`) without claiming
  line 30300. Entitled to (a) or (b) bars (d) on all returns (s. 118(4)(c)) and gives (e) / Ontario s. 9(7.1) excess
  instead; claiming (b) for one dependant ends entitlement to (b) for any other (s. 118(4)(a)).
- **Disability transfer (line 31800 / ON428 58480, s. 118.3(2))**: Unused portion of a dependant's disability credit
  after their own basic personal and age credits (using dependant net income as taxable income).
- **Medical expenses (lines 33099, 33199, s. 118.2)**: Entered per patient with `payerId`, `kind`, and optional
  `careOrSupervision`, enforcing the `(b.1)` attendant-care limit and s. 118.3(1)(c)/(2)(b) disability bars alongside
  `(b)/(c)/(d)` attendant/nursing-home expenses. The limit (`$10,000`, `$20,000` where the payer dies in the year,
  Ontario's indexed: Taxation Act, 2007 s. 23(1) para. 3) is each payer's own for each patient: "the individual" of s.
  118.2(2)(b.1) is the one whose medical expense it is, the payer who claims it (s. 118.2(1) B(d)), and "amounts so
  paid" are those paid for the patient (i) names; each payer's entries for a patient taken in request order against it.
  A patient's death raises no payer's limit. Line 33200 is s. 118.2(1)'s (B − C) + D, nil only where the whole is
  negative (s. 257; D's each E − F is its own formula, so nil each), and Ontario's (EE − FF) + GG the same (Taxation
  Act, 2007 s. 9(20), each GG the federal E − F at Ontario's dollar amount, a credit no less than nil): C beyond the
  payer's own expenses (B) reduces what the dependants' allow, C applying though B is nil. Schedule 1 (and ON428) floor
  line 33099's part (line 110) at nil before adding line 33199; the engine follows the Act, the form's line 33199
  holding D as the worksheet works it and line 33200 the Act's whole. $500 of one's own, $5,000 for a parent with no
  income, net income $30,000 (2026): line 33200 $4,600.00, where the form gives $5,000.00.
- **Spouse transfers (Schedule 2 / ON(S2), s. 118.8, Ontario s. 9(17))**: Transfers unused age, pension, disability,
  infirm-child caregiver (federal), and designated tuition, worked in tax against the transferor's tax (including TOSI
  and Ontario surtax, unlike CRA's Schedule 2 / ON(S2) starting from bracket tax alone) after their own listed credits
  and s. 20(12) deduction as filed.

### Losses, carry-backs, and donations

- **Net capital losses (line 25300, s. 111(1)(b), (1.1))**: Carried indefinitely by loss year at each year's inclusion
  rate (one-half, or stress-case rate; 1988-2000 refused, Scope), applied oldest first up to taxable capital gains (or
  up to `$2,000` against other income from `pre1986CapitalLossBalance`, s. 111(1.1)(b)). Reduces taxable income, not net
  income.
- **Non-capital losses (line 25200, s. 111(1)(a), (8))**: Losses from property, rental and employment (E(a)) beyond s.
  3(c)'s amount (F); deducted after net capital losses (no statutory income cap if explicitly over-claimed). The
  request's and the plan's balances are by loss year, as `netCapitalLosses` are (the year itself and a year more than
  three after it refused; the plan's opening, years before its first), the claim taken off them oldest first (s.
  111(3)(b)(i)) and the year's own loss carried as its year's balance, less what the T1A carries back of it; a loss
  carried back to a preceding year is a balance of its loss year there, after that year's own. A balance is deductible
  in the 20 taxation years after its loss year (s. 111(1)(a), as S.C. 2006, c. 4, s. 57(1) enacted it; calendar years,
  s. 249(1)(c)): one older has expired before the year, and so has every loss of before 2006, to which the 20 years
  don't apply (s. 57(4)): a 2004 or 2005 loss had 10 (S.C. 2005, c. 19, s. 20(1), (3)), its last year 2015, and an
  earlier one fewer (that Act "extend[ed] the carry-forward period for business losses to 10 years", its summary), all
  before any year the calculator takes. What the claim leaves of a balance 20 years old expires at the year's end;
  `carriedForward.nonCapitalLossesExpired` gives both, by person. A claim past the balances not expired is refused.
  Employment is a source of its own (s. 5(2)): line 10100 less union dues and `employmentExpenses` (s. 8(1); T1A Part
  2's employment line, the request having neither 10400, 20700 nor 23100), its loss in E(a) and its income in F only
  where positive. Net income doesn't move (s. 3(d) subtracts the loss as the T1 nets line 22900); the expenses are taken
  as deducted (the request has none of the facts each kind's limit reads, docs/model/README.md, Scope).
- **Loss carry-backs (Form T1A)**: Carried back up to 3 years (`precedingYears`, lines 66250-66270 and 66360-66380).
  Reworks each targeted year and cascades changed carry-forwards (5-year gifts, 7-year AMT carryover, unused tuition)
  through intervening years and into the loss year itself (`common.CarryBackFilings`). Without `precedingYears`, excess
  T1A claims are trimmed in order with `LOSS_CARRYBACK_PAST_THE_LOSS`.
- **Donations (Schedule 9, line 34000, s. 118.1)**: Claimed up to 75% of net income (100% in death year and prior year),
  5-year carry-forward, oldest first. Gifts made while the two are spouses pool (`donations`, s. 118.1(1) (c)(i)(A), the
  maker's status at the gift; a married couple living apart are still spouses; common-law partners aren't through a
  breakdown's separation that lasts at least 90 days, from its first day, s. 248(1) "common-law partner"); those made
  when they weren't remain `ownGifts` / `ownGiftsCarriedForward`. Capital gains on gifts of publicly listed securities
  (`giftedSecuritiesCapitalGains`) carry zero regular taxable inclusion (s. 38(a.1)), adding nothing to line 12700 or s.
  118.1(1)'s 25% `B` limit addition; capital losses on gifted securities remain regular s. 38(b) losses in
  `sharesGainOrLoss`.
- **Gifts carried back from the year of death (s. 118.1(1) "total charitable gifts" (c)(i)(B), (C), s. 152(6)(c))**: A
  final return's own gifts of the year (`ownGifts`), the household's `donations` the person made (`giftsMadeByThem`),
  and their graduated rate estate's gifts (`estateGifts`) may go to the year before (`precedingYears`, the person filing
  in it), whose line 34000 is reassessed to `giftsClaimedInYearBefore` (past its limit, all of net income, taken to it),
  every other return's claim of gifts there held as last assessed (a claim given past what its line 34000 deducted held
  at what it deducted: the household's gifts it left undeducted are the raise's to take, and count in what the year
  before may claim). Each gift is deducted once (s. 118.1(1): "to the extent it is not otherwise included in determining
  an amount that is deducted ... for any taxation year"), so the raise takes, oldest first (s. 118.1(2.1)), only the
  year before's own and the household's earlier gifts no return claims (the earlier gifts the year of death's claims
  took stay with it, "so considered" there), then the person's own gifts of the year of death its returns leave, then
  the pooled ones they made, then `estateGifts` left, then, in that order, those its returns claimed, those claims cut
  by them (the person's first, each final return's line 34000 before its separate return's). What goes back comes out of
  the year of death's pool (Conventions, Gifts ordering); what it takes of earlier gifts, and the minimum tax it carries
  on (s. 120.2(3): a claim cuts the regular tax by its credit but the minimum amount by 4/5 of it, s. 127.531(c)), reach
  the year of death as carry-ins. The response's `precedingYears` row gives the line before and after
  (`giftsClaimedBefore`, `giftsClaimedAfter`) and the change of tax. A row of a person with a separate return of rights
  or things that year (s. 70(2)) gives that return's tax too (`rightsOrThingsTaxBefore`, `rightsOrThingsTaxAfter`;
  `totalTaxBefore` and `totalTaxAfter` remain the final return's line 43500), and `taxChange` is the change across both
  returns: a carry-back that lowers the one total the two share (s. 118.93) can raise the separate return's tax, and the
  tax a carry-back is chosen on counts it. Left out, the claim is chosen (`policy.giftsCarriedBack`,
  `YEAR_OF_DEATH_FIRST`): the year of death's returns claim first, as with none carried back; of the person's gifts of
  the year they leave, the year before's line 34000 rises to the least whose credit takes its federal tax after its
  other credits (as `LEAST_TAX`), never below its claim as last assessed, never taking what the year of death claimed,
  and never what a claim given for the other person needs (a raise takes the earlier gifts first, s. 118.1(2.1), and the
  request's first person's first: one that would leave a later given claim short is lowered by it, to the line as last
  assessed where any raise would, so a chosen claim never refuses a given one); the year of death is then filed again
  with its claims of gifts held and its minimum tax carryover chosen again (its tax can only fall unless s. 118.93's one
  total on a separate return of rights or things drops when unclaimed gifts leave the year's pool, or the year before's
  minimum tax carryover falls under s. 127.531(c) and s. 120.2(3)). A person who died in a preceding year has no
  carry-back: one given is refused, one left out is not chosen. A chosen raise can still meet s. 118.93 in the year
  before, where the other spouse died in it with a separate return: the raise takes household gifts that spouse's one
  total counted, so on the reassessment their lines left out are filled again within the lower total, and claims given
  past it are refused (`precedingYears[].people[].rightsOrThingsReturn.claims`). Refused: a claim on a person not dying
  in the year or not filing the year before, below the year before's line 34000 as last assessed (s. 152(6)(c)
  reassesses for a deduction claimed; lowering one is a request under s. 152(4)); taken to line 9's limit (one the limit
  brings to the line as assessed changes no deduction, neither a carry-back nor a request under s. 152(4), and stands,
  the year as assessed), above it with no gifts of the year of death (nothing to carry back: "in respect of a gift made
  in a subsequent taxation year") or within the earlier gifts no return claims (s. 118.1(2.1) gives a rise those first,
  so one within them carries none of the year of death's back: a request under s. 152(4), not a carry-back; a chosen
  claim then stays as last assessed, and the lost gifts' raise starts a cent past them); past what it may claim (its
  pool, the year of death's gifts with it; the household's gifts taken as the year's carry-forward takes them: the
  second's claim past their own and their estate's first, then the first's past their own, then the second's before
  their estate's (Conventions, The estate's gifts last)), or past what it may take, each gift deducted once (above:
  "must claim no more than the $X of gifts the year before may take", worked with what the preceding years and the
  losses refuse read as not given, and from the year of death's returns' claims as filed, each taken to line 9's limit,
  with what their filing refuses read as not given, then what that reading refuses too (R0 and R1, no third pass; where
  that refuses again, the year's claims aren't known: no gifts are planned back and none is refused for them, the third
  reading's refusal never the request's): a rights or things return's claim past what it may claim takes none of the
  gifts); `giftsMadeByThem` on a person not dying, or where the dying people's together pass the year's `donations` (a
  pooled gift is made "by the individual", one person; each positive one refused, a survivor's, refused on its own, not
  counted). With gifts carried back, the year of death's returns' claims (line 34000, `finalReturnClaims`,
  `rightsOrThingsReturn.claims` and s. 118.93's caps) are refused as the request gives them, before the gifts go back:
  on the year carrying in what its preceding years, reassessed for the losses alone, leave it (s. 152(6)(c); "total
  charitable gifts", "deducted ... for any taxation year"), the earlier gifts the year before takes back still in it, as
  the reference model checks them too (`LossCarryBackModel.refusalsAsGiven`), and the year is then filed with them as
  claimed: the cut neither rescues a claim refused as given nor refuses one that stood.

### Foreign tax, minimum tax, and refundable credits

- **Foreign tax (ss. 20(11), 20(12), 126(1); Ontario s. 21)**: Foreign property tax above 15% deducts under s. 20(11),
  applied separately to each property: each T5 slip (boxes 15 and 16), each T3 slip (boxes 25 and 34), and any unslipped
  foreign income and tax together (in projections, each personal non-registered account issues its own T5 slip for its
  foreign income and tax). Up to 15% per property is credited federally then in Ontario against net foreign non-business
  income (foreign income less s. 20(11), s. 20(12), and `foreignCarryingCharges` under ss. 4(1)(a), 4(3), and
  126(1)(b)(i), floored at zero); unused credit deducts under s. 20(12) via fixed-point iteration (`CREDIT_FIRST`:
  minimum whole cent leaving no foreign tax uncovered, handling Ontario s. 20(2) income-order flips and AMT special
  foreign tax credit switches deterministically). Coverage is the return's as filed at the deduction: each round gives
  the federal credit the whole creditable tax as its room, to show what it could take, while the amount deductible under
  s. 126(1), the special foreign tax credit and Ontario's credit (its D that deductible amount) read the tax the
  deduction leaves, Ontario's counting only what it takes off Ontario's tax; the rest of the return (the federal tax,
  the minimum tax test and what follows from it: T691's tax, Ontario's additional tax and carryover) reads the federal
  credit as filed, so each round is the filed return at its deduction but for line 40500. Where the dividend tax credit
  leaves the federal tax short of the tax left while (b) reaches it, D takes it all and Ontario's credit is nil, so the
  whole creditable tax is deducted. Rounds that run out (200) claim from the last round's deduction and warn
  `FOREIGN_TAX_DEDUCTION_NOT_SETTLED`, a target missed: the claim is one s. 20(12) allows.

- **Alternative minimum tax (T691, 2024 rules, never in death year)**: 20.5% of recomputed adjusted taxable income (100%
  regular capital gains, 30% of `giftedSecuritiesCapitalGains` under s. 127.52(1)(d.1), un-grossed dividends, 50%
  disallowance of union dues, non-commission employment expenses, disability supports, moving expenses, carrying
  charges, enhanced CPP, child care, the northern residents deduction (s. 127.52(1)(h)(iv), T691 line 62: the payroll
  calculator's return alone takes one), and non-capital losses) over the 4th-bracket exemption, less 50% of credits and
  80% of donations. Ontario adds `5.05 / 20.5` (unrounded, s. 19.2(3.1) I) plus surtax and denies the Ontario tax
  reduction (s. 20(9)(a)) and LIFT (s. 21.1(2)(d)) wherever the federal tax is determined under Division E.1 (T691 Part
  5 line 11 positive, however little of it the additional tax's share keeps). Additional tax (s. 120.2(3)) carries
  forward 7 years (never offsets TOSI). In the year of death no minimum tax is payable and none is carried (s.
  127.55(c)); T691's Part 1 lines show nil there unless line 40427 applies a carryover, which still stops at the s.
  127.51 minimum amount, Part 1 worked for it (Readings).

- **Canada workers benefit (Schedule 6, line 45300, s. 122.7) and advances (line 41500, s. 122.72)**: Federal-only
  refundable credit on employment working income (before s. 8) and adjusted net income (without s. 20(1)(ww)), with
  secondary-earner exemption (s. 122.7(1.3)) and post-June-30 death eligibility (s. 122.7(12)).
  `fullTimeStudentOver13Weeks` excludes a full-time student for more than 13 weeks without an eligible dependant under
  s. 122.7(1) "ineligible individual" (b) and as an eligible spouse (their cohabiting spouse remains an eligible
  individual without an eligible spouse or s. 122.7(1.3) exemption and takes `s. 117(2.1)(b)(i)` ACWB add-back including
  the ineligible cohabiting spouse's box 10). Advances (`basicAdvancedWorkersBenefit`,
  `advancedWorkersBenefitDisabilitySupplement`) are added back on line 41500 as each return is filed (Schedule 6 Step 4,
  `Schedule6.addBacks`: the lesser of the year's benefit and the advances s. 117(2.1)(b) attributes), and line 41500 is
  in line 42000 (the T1's lines 139 to 141) and so in line 43500 and the balance: s. 117(2.1) deems the tax payable "the
  total of the amount otherwise computed" and the advances. Net tax owing reads them so (s. 156.1 isn't among s.
  117(2.1)'s exceptions), and takes all of line 45300 off: the advances, paid out as they are deemed paid (s.
  122.72(1)), leave nothing of themselves to credit again.

- **Ontario LIFT (s. 21.1)** and **CARE (ON479-A, line 63050, s. 103.0.2)**: LIFT uses s. 122.6 year-end cohabiting
  income (excludes a spouse who died in the year). CARE is a refundable credit (`75%` down to `0%` past `$150,000`,
  unindexed) on line 21400 using supporting-person family adjusted income (adding back s. 20(1)(ww) split income per the
  Act, unlike ON479-A) and reduces Ontario's instalment base (s. 115(3)).

- **Refundable medical expense supplement (line 45200, s. 122.51)**: worked after the returns, as the workers benefit
  is, for each eligible individual (18 by the year's end: "before the end of the year, has attained the age of 18
  years", so one dying before their 18th birthday never is; a birth date gives the age attained, at death for one dying
  in the year, as for s. 118(2)'s 65; employment income net of lines 21200 and 22900 at least the indexed $2,500;
  resident throughout, which the request assumes) with a line 21500 or a s. 118.2 amount: the lesser of the indexed
  $1,000 and 25% of line 21500 plus D over the appropriate percentage (the amount the formula in s. 118.2(1) determines
  on the return's own facts, line 33200 where the return claims it all; a final return's beside a separate return
  whatever it claims, the separate return's never: Readings, The supplement's D), less 5% of adjusted family income over
  the indexed $21,663; nil where negative (s. 257). Adjusted income is s. 122.6's: each one's net income with the s.
  20(1)(ww) deduction added back, the spouse's where the two are cohabiting spouses at the year's end (neither dying in
  it); a s. 70(2) return's rights or things are no income of the individual's for the year (s. 70(2): included "unless
  ... elected otherwise"), so neither (c) nor adjusted income counts them. The response gives every line of the Federal
  Worksheet's line 45200 section (`line45200Worksheet`) and s. 122.51(1) (c)'s income, each at the cent. Where a printed
  line and the Act's amount part, the line keeps its number and holds the Act's: line 2 is s. 122.6's adjusted income
  less line 1 (the s. 20(1)(ww) add-back, net of losses split income absorbed), where the form has the UCCB and RDSP
  repayments (none the request holds); line 4, the form's UCCB and RDSP income, is nil. Step 6 writes it on line 45200,
  in line 48200.

### Final returns and rights-or-things returns

- **Death-year capital losses (s. 111(2))**: On the final return and the year before death, carried-in and current-year
  net capital losses deduct against *any* income on line 25300 (balances remaining after gains apply at their original
  loss-year inclusion rates). In both years the year's own net capital loss (Schedule 3 line 19900) is "not claimed ...
  for any other taxation year" (s. 111(2)(a)'s (1)(b)), so the year may deduct it too: `netCapitalLossForYearClaimed`,
  on line 25300 after the balances of preceding years and before a later year's carried back (s. 111(3)(b)(ii)), the
  claim the taxpayer's ("such portion as the taxpayer may claim", s. 111(1)); what it leaves is T1A's amount R. Beside a
  positive claim, a carried-in claim left out takes every balance of the preceding years (the only claim (3)(b)(ii)
  allows), a later year's only once the year's own is all claimed, the most the year can use of it (what room the
  earlier claims and the year's own leave, never past it); given, one short of those balances' most refuses it. A
  carried-in claim given that takes any of a later year's balance is refused beside the year's own claim given short of
  the loss (nothing of the later year's "until the deductible net capital losses ... for preceding taxation years have
  been deducted"); beside it a claim left out is all of the loss, and beside a carried-in claim given short of the
  preceding years' balances' most it is nil (those balances come first); a claim left out is never refused. Otherwise,
  left out, it is chosen with the carry-back (Conventions, The year's own net capital loss). Where the Act and the guide
  part: T4011 claims the year of death's own loss "as a negative amount in brackets at line 12700" and says net capital
  losses of other years "cannot ... create a negative taxable income"; the Act deducts the claim "in computing the
  taxable income" (s. 111(1)), the whole of it past the gains (s. 111(1.1)(b) as s. 111(2)(b) reads it), and s. 111(8)
  "non-capital loss" E(b) counts "an amount deducted under paragraph (1)(a.1) or (b)" in the year's loss. So the claim
  is on line 25300 and deducted whole: past the room it is a non-capital loss of the year.
- **Losses the estate transfers (s. 164(6))**: On the final return, `capitalLossesTransferred` (the graduated rate
  estate's capital losses the legal representative elects the deceased's, in full: its T3 Schedule 1 line 1646) are
  "deemed ... to be capital losses of the deceased taxpayer ... in the taxpayer's last taxation year" (s. 164(6)(c)): in
  Schedule 3's total (line 19700), so in s. 3(b), the year's net capital loss (line 19900) and the minimum tax's gains.
  The estate's terminal loss elected (s. 164(6)(b), (d)) "is deductible in computing the income of the taxpayer for the
  taxpayer's last taxation year": (d) moves "the amount of any deduction described in paragraph (b)", s. 20(16)'s
  terminal loss, a deduction "in computing a taxpayer's income for a taxation year from a business or property" of the
  amounts "wholly applicable to that source" (s. 20(1)), and s. 3 has no place for it but a source; so it is deducted in
  computing the deceased's income from the source the class belonged to, against their income from that property or
  business first (s. 3(a) nets within a source), only the excess a loss from it, in s. 3(d) and s. 111(8) "non-capital
  loss" E(a) (s. 9(2), a loss "from that source"), never set against another source's income. A reading settled from the
  words by two independent readings (the review's and a reader's given only the Act, 2026-12-11); not held: a loss of a
  source of its own always (the reading first built: it can't be, where the deceased had income from the same property,
  and it found a non-capital loss the law doesn't), a deduction from income from property as a whole (netting the
  deceased's interest and dividends, another source), or a deduction in no source (outside E(a)). Which source is a fact
  the law asks, so the request gives it: `rentalTerminalLossTransferred` for a class of the rental property whose rents
  are on line 12600, deducted in computing them (line 12600 on the response is the request's `rentalIncome`, the line as
  first filed, less it, as the T776 takes a rental property's terminal loss and T1-ADJ amends the line, s. 164(6)(e)), a
  line below nil the rental loss in E(a); `terminalLossTransferred` for a class whose business or property has no income
  on the return (a business, which the request doesn't model, or a building no longer rented), a loss from that source,
  on line 23200. The engine keeps the rents as one source, as line 12600 nets the T776's properties, and the deceased's
  interest and dividends as one source of property, so a terminal loss is never netted against them. Rents $10,000 from
  the building, an RRSP deduction of $8,000, $10,000 elected on it: line 12600 nil, income nil, no non-capital loss.
  Interest $10,000 only (the building empty), the same otherwise, given as `terminalLossTransferred`: s. 3(a) $10,000,
  (c) $2,000, income nil, the year's non-capital loss $8,000 (E $10,000, F $2,000). Rents $6,000, interest $10,000, an
  RRSP deduction of $8,000, $10,000 elected on the building: line 12600 −$4,000, the non-capital loss $2,000 (E(a)
  $4,000, F $2,000). Each is refused positive on a person not dying in the year. s. 164(6)(f): "in computing the taxable
  income of the deceased taxpayer for a taxation year preceding the taxpayer's last taxation year, no amount may be
  deducted in respect of an amount referred to in paragraph (c) or (d)". So the T1A's lines are held to what the year
  could send back without the elections: the net capital lines in all at most min(N − c, O), N the year's net capital
  loss, c the year's own claim, O the net capital loss without the capital losses transferred; the non-capital lines in
  all at most the year's non-capital loss worked out again without either election (the transferred losses out of s.
  3(b) and their sources, line 12600 as first filed, the year's own claim cut to its own part, c less N − O at least
  nil, the other claims as made). Lines past either cap are refused where preceding years are given and cut with
  `LOSS_CARRYBACK_PAST_THE_LOSS` where they aren't, as lines past amounts L and R are; the carry-back search never
  proposes one (Readings, s. 164(6)(f)'s caps). CRA's guides agree, as evidence only: T4013, "The elections do not
  affect the return of the deceased person for any year before the year of death"; T4011 (2023), "A net capital loss
  realized in this first tax year cannot be applied to any tax year before the year of death". What the estate may elect
  (s. 164(6)(c)'s excess, (d)'s non-capital and farm loss) is the estate's to check, not this request's.
- **Separate rights-or-things return (s. 70(2), s. 118.93)**: Salary owed for a pay period ended before death may be
  elected onto a separate return (`rightsOrThingsReturn`) with its own brackets, s. 118(1)/(2) amounts, no Ontario
  health premium (s. 24(5)), no s. 111 losses, and basic-only Ontario tax reduction (s. 20). s. 118.93 holds the credits
  both returns claim under its listed provisions (ss. 118(3), (10), 118.01 to 118.7, 118.9) together to what one return
  could deduct, not each line to its one-return amount; Ontario's s. 8 para. 11 the same for its own
  (`finalReturnClaims` and `rightsOrThingsReturn.claims`, refused past either, `SeparateReturnLimits`). Each credit the
  separate return claims is the deceased's own entitlement carried over (s. 70(2)(c); Readings, The separate return's
  credits): every income-measured amount of ss. 118 to 118.7 is worked on the final return's figures, not the separate
  return's own income (the basic personal, age, spouse and eligible dependant amounts' income tests on its net income,
  line 33200's 3% on its line 23600, the Canada employment amount on its employment income), so a separate return of
  salary owed beside a final return with no employment income has no Canada employment amount. Where the request leaves
  the claims out, `FinalReturnClaims.LEAST_TAX` weighs, besides the splits that hold each shared line to one return's
  (the final return's least of s. 118.3's and s. 118.2's, or all of s. 118.3's on it), two choices, each two ways
  (`RightsOrThingsReturns.listedOnTheReturns`): the s. 118.2 amount claimed first on the final return, or all of it on
  the separate return; the final return claims of the listed lines (s. 118.2's, s. 118.3's, s. 118(10), s. 118(3), s.
  118.7, s. 118.01, s. 118.05, in that order) the least that leaves its tax where all would, each line at most one
  return's, or all of them at the deceased's own (the request's own default for the final return's claims left out: its
  line 33200, on 3% of its own income, can pass one return's, s. 118.93 holding the total, not each line), all of them
  at most what one return's total leaves after the final return's tuition (Conventions, s. 118.93's one total), the
  province's apart; and last the request's convention's own up to three ways as a request giving them files (the final
  return's claims given with every line left out, the same with its s. 118.2 amount nil when medical expenses are
  present, and the same with its s. 110 deductions on the separate return when positive, the separate return's claims
  absent: Conventions, s. 118.93's one total, (ii) and (iii)), where the final return's lines left out are filled before
  the separate return's gifts and the separate return's gifts before its lines, an order the splits above don't give
  (they hand the separate return its lines and leave its gifts what the total then has); the ways weighed in that order,
  the least first, the one chosen the least household tax less the payments the returns deem, to the cent as the returns
  file it, of every way weighed, an earlier one kept on a tie, so the choice is never more tax than a way of the
  convention a request can give without a line (`RightsOrThingsReturns.addConventionsWays`); the separate return claims
  the rest of one return's total in the same order, line 33200 first whichever return claims it first (as the request's
  own default claims it), each line within the deceased's entitlement and, but line 33200, one return's (Conventions, s.
  118.93's one total: the total and the tuition in it). The tuition stays as the final return claims it; the gifts keep
  their own cap. The least of the shared lines is found on the final return before its gifts (the order the gifts' own
  claim follows: the claims weighed on tax before gifts, then the gifts to the tax left), so a return whose gifts would
  take its tax anyway still claims the shared lines its tax before them needs. Two listed credits at the same rate move
  nothing federally where both returns use them; the choice moves the province's credits, the credits a return with no
  tax would waste, and each return's rounding, not the supplement (its D the final return's formula amount whatever the
  split: Readings, The supplement's D). 2025, the credits design's case: $7,000 of salary on the final return, $5,000
  elected, $3,000 of medical expenses, neither return with tax, so every way ties and the first weighed is kept (the
  first way: the final return's least of s. 118.3's and s. 118.2's, line 33200 nil, its other listed lines left out and
  claimed in full): one return's listed total $4,911.00 (line 33200 on 3% of $12,000, $2,640.00); the final return
  claims the Canada employment amount $1,471.00 and the CPP and EI amounts $800.00, the separate return line 33200
  $2,640.00, the rest (within the deceased's $2,790.00, on 3% of the final return's $7,000); the supplement $697.50 on
  the final return's $2,790.00 (`separate-return-listed-credits-held-together`). A choice among more splits (a share of
  the s. 118.2 amount on each return, a line other than these orders) isn't weighed. The response writes both returns'
  lines, so each can be filed from it: the final return's in `tax.federalCredits` and `tax.provincial.credits`, the
  separate return's in `tax.rightsOrThingsCredits` (its Schedule 1, T1 lines 30000 to 33500) and
  `tax.rightsOrThingsProvincial` (its ON428, the province's lines), and its Division C s. 110 deductions in
  `tax.rightsOrThingsOtherPaymentsDeduction` (line 25000, s. 110(1)(f)), `tax.rightsOrThingsTreatyExemptDeduction` (line
  25600, s. 110(1)(f)(i)) and `tax.rightsOrThingsUsSocialSecurityDeduction` (line 25600, s. 110(1)(h)). Under ITA ss.
  70(2)(c) and 114.2, each s. 110 line is capped at the deceased's entitlement on the final return and the two returns'
  combined s. 110 deductions are held to one return's total (`otherPaymentsDeduction`, `treatyExemptDeduction`,
  `usSocialSecurityDeduction` on `finalReturnClaims` and `rightsOrThingsReturn.claims`, refused per line past
  entitlement and on `rightsOrThingsReturn.claims` past s. 114.2's one-return total). When both returns' claims are left
  out, `FinalReturnClaims.LEAST_TAX` weighs the least-tax s. 110 amount moved to the separate return across federal and
  provincial bracket and zero-tax corners (moving s. 110(1)(h) before s. 110(1)(f)(i) before s. 110(1)(f), keeping the
  least on the separate return on a tie) alongside keeping s. 110 on the final return; active s. 110 lines are reported
  in `elections[]` as `"ITA s. 114.2, T1 line 25000"`, `"ITA s. 114.2, T1 line 25600 (s. 110(1)(f)(i))"` and `"ITA s.
  114.2, T1 line 25600 (s. 110(1)(h))"` (prefixed with `"ITA s. 70(2), "` for the separate return) and written back.
  Each s. 110 line the request's claims state is written back as filed, a nil one included (s. 110(1): "there may be
  deducted" is the taxpayer's choice), never filled again where the calculator raises the other return's claims. Each
  listed line of either return the request leaves out is an election of its own, however the calculator filled it (its
  split, or the convention's rest of one return's total beside claims given; Conventions): `elections[]`, an amount a
  line, federal and the province's, the line as filed, named "ITA s. 118.93, T1 line 31600", the province's "ITA s.
  118.93, ON428 line 58440", the separate return's with "ITA s. 70(2), " before it, each written into the request
  returned (`finalReturnClaims` and `rightsOrThingsReturn.claims`, every listed line of both), so the elections given
  back as both returns' claims file the same. The separate return's gifts claim left out is written back wherever the
  year as the request gives it has gifts its returns could claim (the household's, the deceased's own, their estate's,
  or a claim of them given), nil where the gifts carried back to the year before leave it none: the request returned
  files each reading of the year the refusals make, the year before its gifts go back among them. Claims given are filed
  as given (the lines they leave out the request's convention's) and only then written in, so a refusal reads the
  request alone. A candidate split past what s. 118.93 or the province's counterpart lets the returns claim as their
  filing reads them (worked on the year as if no separate return were filed, whose figures can differ from the filing's
  where a return's own claim is open, as a refused one is read) is no lawful split: the choice passes it over, and it
  refuses nothing of the request's.

### Self-employment: T2125 and Schedule 8 Parts 4 and 5

- **T2125 (ITA s. 9, 18(1)(a), (h), 67.1, 18(12))**: `businesses[]`, one Form T2125 a business carried on alone, its
  fiscal period the calendar year (s. 249.1(1)(b), s. 11(1): a separate return under s. 150(4)(b) is never reached),
  each field its line, the business part only (s. 18(1)(a), (h)). `T2125Lines.of` (pure, read by the calculator through
  `PersonalTaxRules.t2125`, which gives it the year's s. 67.1 shares) works Parts 3A or 3B (3C = 3A − 3B, 3F = 3D − 3E,
  3G and line 8000 = 3C + 3F; 3O = 8290 + 8230; line 8299 = 8000 + 3O), Part 3D for business and commission income (3V
  the costs, 8518 = 3V − 8500, 8519 = 3P − 8518; a professional's T2125 has no Part 3D, refused where given, and its 4A
  is line 8299), Part 4 (line 8523 is the deemed amount: 50% of the food, beverages and entertainment paid, s. 67.1(1),
  and the specified percentage, 80%, of a long-haul truck driver's, s. 67.1(1.1), (5); each kind's at the cent, half up,
  before line 8523 adds them; line 9368 the expenses with 8523; 9369 = 4A − 9368), Part 5's 5D (9369: no partnership)
  and Part 7 (7M = 7J + 7K + 7L; 7N = 5D at least nil, s. 18(12)(b)'s income "computed without reference to the amount";
  7P and line 9945 the lesser; 7O, what (b) denies, next year's 7L by (c); never a loss). Line 9946 = 5D − 9945. Amount
  3B is held to 3A ("included in amount 3A").
- **T1 lines**: each T2125's line 8299 on 13499, 13699 or 13899 by its `type`, its line 9946 on 13500, 13700 or 13900;
  line 27 their total. Each business is a source of its own (s. 3, s. 111(8) E(a)): a loss of one is the year's
  non-capital loss whatever another's income (which is F's), into the pool, the T1A carry-back and the opening
  `nonCapitalLosses` as any loss is.
- **CPP (CPP Act ss. 10, 13, 14)**: line 27 at least nil is the self-employed earnings (s. 14). The calculator gives it
  to payroll's `PayrollDeductionCalculator.onReturn` with either the taxpayer's per-employer `t4Slips` (T4 boxes 16,
  16A, 18, 24, and 26, refused alongside `payDeductions`, running Schedule 8 Part 3 without self-employment or Part 5
  with it and reconciling multi-employer CPP/EI overpayments on lines 44800 and 45000) or, when `t4Slips` is empty, the
  year's pay as one employer's T4 (its CPP and EI deducted as required, worked as the standalone return works them) and
  the `Contributor` (its birth date, death, election and disabled months; in the year a retirement pension becomes
  payable, s. 19(d)'s exemption): s. 13's months and s. 10's contributions on Schedule 8 Part 4 (no employment income)
  or Part 5 (beside it), whose lines 30800 and 22215 the return then takes. Line 22200 is s. 60(e)'s (half the s. 10(1)
  contribution, all of s. 10(1.1) and (1.2)'s), subdivision e (no loss made of it), and half of it is added back for
  minimum tax (s. 127.52(1)(j)(iii), T691 line 57); line 31000 s. 118.7 B(c)'s, the excess over the deduction, with
  Ontario's line 58280 at its lowest rate (Taxation Act, 2007 s. 9(9)); both are among the credits a spouse's transfer
  and the tuition credit count before them (s. 118.8 C(a), s. 118.61(2)(b); Ontario's s. 9(17)). Line 42100 is in line
  43500, never in net tax owing (s. 156.1(1) A's taxes). `schedule8` gains Part 4's or 5's line 1 and lines 10 to 12 (43
  to 45), wherever the person has a business. Line 1 is the form's: "line 12200 ... plus line 27", "prorated according
  to the number of months (from line A of Part 2)" (its note), a loss kept, since line 3 is where the form enters "0" if
  negative; at least nil, line 3 is s. 13's contributory self-employed earnings, the contributions' base (age 70 past,
  no month counts: line 1 nil whatever line 27; six months of $79,116.30: $39,558.15; a loss of $37,833.56 in a whole
  year: −$37,833.56). The alternative not taken, s. 14's figure (line 27 at least nil, not prorated), is line 3's input
  before the months, not line 1. Line 42120 is nil: a self-employed person's EI needs an agreement no request has
  (docs/model/README.md, Scope).
- **Earned income**: each business's income, a loss not netted, is s. 63(3) "earned income" (c) for child care, s.
  122.7(1) "working income" (c) for the Canada workers benefit and s. 122.51(1) "eligible individual" (c)(ii) for the
  medical expense supplement (its worksheet's `incomeFromSources`).
- **Instalments (CPP Act s. 33)**: the contributions follow the tax's instalments: where the tax's are required (the
  threshold reads net tax owing, the tax's alone) and the year's contributions are over s. 33(1)'s $40, each instalment
  day carries their part beside its tax by each method (s. 33(3): a quarter of the year's or of last year's
  `selfEmployedContributionsLastYear`, or the no-calculation shape on last year's and
  `selfEmployedContributionsYearBefore`; the reminders' the no-calculation's, CPP Act s. 34(4)(d), the Minister's
  notices: s. 34(4) has the contributions' own measure for interest, s. 36 applying the Income Tax Act only "subject to
  this Part", and its (a), the year's contributions less $40, is no row: the rows are what s. 33(3) asks); otherwise
  they're paid with the balance (`selfEmployedContributionsByInstalments`). The contributions are s. 10's required total
  (Part 4 line 14, Part 5 line 47).
- **The filing day (s. 150(1)(d)(ii))**: June 15 for a person who carried on a business or their spouse; the balance is
  still due on the balance-due day (s. 248(1)), and the response writes no filing day, so nothing moves.
- **What a request with a business must give**: a `birthDate` (s. 13(1)(a) counts the months from 18 to 70), and, with
  employment income (`employmentIncome` or salary owed at death, `employmentIncomeOwedAtDeath`, employment income all
  the same), no `payDeductions` (Schedule 8 Part 5 reads the T4s' boxes 16, 16A and 26, which `payDeductions`' claimed
  lines don't give): each refused on its field. Without employment income, `payDeductions` given are claimed as given
  (lines 30800, 22215, 31200: s. 118.7 B(a), s. 60(e.1)): Part 4 reworks no employment contribution, so a business
  doesn't move them.

### CPP/EI from pay, instalments, and elections

- **Standalone CPP/EI from pay**: When `payDeductions` is omitted, computed as one employer's contributions with
  proration for age 18/70, death, `disabledMonths`, CPT30 stop/revocation (`cppElectedToStop`, `cppElectionRevoked`,
  docs/model/cpp.md), and s. 19(d) pension-start-year basic exemption.
- **Instalments and balance-due day (ss. 156, 156.1, 161, 248(1))**: Due March 15, June 15, September 15, December 15
  (extended past federal holidays via `dueDate`/`paymentDate`, docs/model/conventions.md; none on/after death, s.
  156.1(3)) when the year's net tax owing and one of the two preceding years' are over `$3,000` (s. 156.1(2)(b)). The
  calculator gives each day's amount by each option: the current-year estimate (s. 156(1)(a)(i)), the prior-year base
  (s. 156(1)(a)(ii)), the no-calculation option (s. 156(1)(b)) and CRA's reminders (s. 161(4.01)(d)); the plan's
  `InstalmentMethod` (`planning.person`) chooses among them: `AUTO` follows the reminders where CRA sends them,
  `QUARTERLY` pays the prior-year option on each day (less what's withheld by the day), `NONE` pays all on the
  balance-due day. The current-year, prior-year and no-calculation options work on the instalment bases, one a tax
  (`InstalmentBases`, `PersonalTax.instalmentBases()`; the request's `instalmentBasesLastYear` and
  `instalmentBasesYearBefore`, the plan's `opening.instalmentBases`): Part I's, line 42000 less line 41800 (Reg. 5300:
  the tax payable under Part I, line 41500 in it by s. 117(2.1), nothing deemed paid under s. 120(2) in a province with
  a collection agreement; the workers benefit and the supplement aren't s. 120(2)'s, so they stay in), Part I.2's, line
  42200 (s. 180.2(6) applies sections 155 to 156.1 to it), Part X.5's, line 41800 (s. 204.94(4) the same), and the
  province's under its own Act (Ontario's Taxation Act, 2007 s. 115(3): its tax less what s. 84 deems paid). Each day's
  amount is each tax's, floored and rounded to the cent on its own, the day's their total: s. 156(1)(b)(ii)'s "1/2 of
  the amount, if any, by which" last year's base exceeds half the year before's is each tax's, so one tax's fall never
  offsets another's rise (the year before Part I $8,000 and Part I.2 $4,000, last year Part I $10,000 and nil:
  September's no-calculation amount is $3,000.00, where one summed base would give $2,000.00). Ontario's base is as s.
  115(3) writes it, its tax "less the amount deemed by section 84 to be paid", with no floor (s. 115 says "the amount,
  if any, by which" wherever it means one; s. 257, which s. 1(5) brings in, reaches only an algebraic formula), so
  negative where the CARE credit passes the tax, and the request and the plan's opening take a negative `provincial`
  base; Reg. 5300's federal bases, "the amount by which" (a) exceeds (b), never are. A payment worked on a base is never
  below nil ("shall pay ... an amount"), and s. 115(1)(b)(ii)'s "the amount, if any, by which" last year's base exceeds
  half the year before's subtracts a negative half as written: after a year of −$2,250, a year of $3,000 pays no March
  or June amount and $2,062.50 in September and December, a quarter of the shortfall more each
  (`instalment-base-provincial-below-nil`). The text's oddity, built as written; not taken: the base floored at nil (the
  words set no floor). The days' amounts are s. 156(1)'s on each base, the province's Act the same shape (Ontario's s.
  115(1)): the engine sizes every base's days so, the province's with them. A s. 70(2) return's tax is in no base
  (another person's). Net tax owing (s. 156.1(1), `PersonalTax.netTaxOwing`, one figure read by the year's test, next
  year's reminder and the projection) is line 42000 with line 41500, plus lines 42200 and 42800, less line 43700, less
  by s. 156.1(1.1)(b) the credits relating to those taxes that are payable by the balance-due day: lines 45300 (s.
  122.7(2), deemed paid at the end of the year), 45200 (s. 122.51(2)) and the province's (line 47900; Ontario's CARE
  credit, deemed paid on the balance-due day, s. 84(1)), CRA's instalment chart the same; at the cent, never below nil
  (s. 257: s. 156.1(1)'s formula, a negative amount nil), so where the credits pass the tax it is nil while the
  province's base beside it may be negative (two figures, each by its own words: the base sizes the province's
  instalments, net tax owing the test and CRA's reminders). A past year's net tax owing given (`netTaxOwingLastYear`,
  `netTaxOwingYearBefore`, the plan's `opening.netTaxOwing` and `opening.netTaxOwingYearBefore`) is refused below nil; a
  past year's provincial base isn't. Ontario's base −$2,250 beside the year's net tax owing nil and the next year's
  $3,000: the reminders ask September and December half of $3,000, $1,500.00 each, not half of what $3,000 exceeds half
  of −$2,250 by (`instalment-base-provincial-below-nil`, Sam). Out: the GST/HST credit, the child benefit and Ontario's
  Trillium benefit (paid after the balance-due day), CPP and EI overpaid (not tax credits), instalments paid (payments),
  a s. 70(2) return's tax (another person's, s. 70(2)(a)); line 42200 is Part I.2's alone (an EI benefit repayment isn't
  modelled). The reminders' amounts are the Minister's notice (s. 161(4.01)(d)), which CRA works from net tax owing.
  Each return emits next year's `instalmentReminder`. Balance-due day is April 30, or for a death from November 1 to
  April 30 six months after the day of death (s. 248(1) "balance-due day" (b)), each past a holiday.
- **Pure vs. electing engine**: `DefaultPersonalTaxCalculator` requires all elections explicitly (`Elected`);
  `ElectingPersonalTaxCalculator` (used by endpoints, MCP tools, and projection) fills omitted elections under
  `PersonalTaxPolicy` (`PensionSplitting.LEAST_TAX`, `RightsOrThingsReturn.LEAST_TAX`, `FinalReturnClaims.LEAST_TAX`,
  `HouseholdClaims.LEAST_TAX`, `ForeignTaxDeduction.CREDIT_FIRST`, `LossesClaimed.MOST_THE_YEAR_CAN_USE`,
  `LossCarryBack.MOST_TAX_A_DOLLAR_FIRST`, `GiftsClaimed.LEAST_TAX`, `GiftsCarriedBack.YEAR_OF_DEATH_FIRST`,
  `ForeignTaxCredit.IN_FULL`, `ProvincialChoice.LARGEST_AMOUNTS_FIRST`, `SeparateReturnClaims.LEAST_TAX`), records each
  choice in `people[].elections[]`, and files the completed request on the pure path
  (`PersonalTaxCalculator.optimized`).

## Readings

- **Ontario foreign tax credit's tax otherwise payable (TA 2007 s. 21(4) para. 2)**: The Division without ss. 19.1 and
  19.2, worked again on the tax before the dividend tax credit: the s. 15 carryover with no dividend tax credit off its
  s. 15(1)(a) room, the surtax on what it leaves, and the s. 20 reduction on that tax (s. 20(10)'s own tax otherwise
  payable leaves out only ss. 21, 21.1 and 22; s. 20(9)(a) still bars it under minimum tax). T2036 note (4) zeroes lines
  70 and 72 and works line 80 again, but keeps line 57's dividend tax credit in the carryover's room (lines 56 to 60),
  so the return departs from the form where that credit cut the carryover.
- **Foreign tax credit's share (ITA s. 126(1)(b); TA 2007 s. 21(2) B)**: Federally "that proportion of the tax for the
  year otherwise payable ... that (i) [the qualifying incomes] ... is of (ii) [the income without s. 20(1)(ww), less
  (A)(III)]", the tax × (i) / (ii); in Ontario "multiplying the tax otherwise payable ... by the ratio of E to F", E the
  federal (b)(i) amount and F the income earned in Ontario with the split income less H, the federal (ii)(A)(III)
  amount. (III) and H take only what is deducted under ss. 110.6, 110.61, 110.62 and 111(1)(b), or deductible under s.
  110(1)(d) to (g) and ss. 112 and 113; an RRSP deduction, carrying charges and the year's losses come off the income
  outside them, so they lower (ii) and F and not (i) and E. The two incomes differ where those deductions pass the
  income besides the split income: (ii) is s. 3 worked anew without the s. 20(1)(ww) deduction, so they come off the
  split income too, nil where they take it all; F's G is the income as computed, floored at nil after the s. 20(1)(ww)
  deduction, with the split income added (the federal share nil, Ontario's not). Nothing caps either ratio: s. 126(1)'s
  only bound is (a)'s "not exceeding" (b), and where the Act limits a credit by the tax it says so (s. 126(2)(c)). So
  where (ii) is below (i) the share is more than 1 and the limit more than the tax otherwise payable. T2209 note (2)
  uses the net income where the foreign income is more, and T2036 lines 2 and 3 take T2209's: the return departs from
  both forms there, and the trust's credits read the same words. In Ontario the share above 1 moves B where the tax the
  credit comes off takes in more than the tax otherwise payable (s. 19.2's additional tax, which s. 21(4) para. 2 leaves
  out).
- **The foreign tax credit deductible and deducted (ITA ss. 126(1), 126(7), 127.54(2)(a), 120.2(3)(c)(ii); TA 2007 s.
  21(2) and (3))**: Two figures. The amount *deductible* under s. 126(1) is the lesser of (a) the non-business-income
  tax and (b), on s. 126(7)'s "tax for the year otherwise payable", the tax payable "before making any deduction under
  any of sections 121, 122.3, 125 to 127.41" (after the s. 118 to 118.9 credits and the s. 120.2 carryover, before the
  dividend tax credit), with no other cap. s. 120.4(3) keeps tax payable at least (A + B) − (C + D): A the tax on split
  income, B s. 117(2.1)'s amount (the Canada workers benefit advances), C the disability credit, D the amounts that "may
  be deducted under section 121 or 126 in computing the individual's tax payable" in respect of split income. In s.
  126(7)'s tax, "before making any deduction" under ss. 121 and 126, D is nil: D is one item for both sections, and its
  s. 126 part can't enter s. 126's own base, which would make the credit turn on itself. s. 126(7)'s A leaves out s.
  117(2.1)'s addition, which s. 117(2.1) adds to tax payable "except for the purposes of sections 118 to 118.9, 120.2,
  121 and Subdivision C", where s. 126 is. But B is "the lesser of the amounts determined under paragraphs 117(2.1)(a)
  and (b)", those paragraphs' amounts, not "the amount added" (as A is, "the amount added under subsection (2)"), and s.
  120.4(3) applies "notwithstanding any other provision", so the Subdivision C exception doesn't reach it: where the
  floor binds in s. 126(7)'s computation, the base is (A + B) − C. A specified individual (s. 120.4(1)) is one resident
  in Canada at the end of the year (immediately before a death) and, under 17 before the year, with a parent resident in
  Canada in it: the engine takes every return's person as one, each taxed as a resident throughout
  (docs/model/README.md, Scope: leaving Canada, and no other country's residence rule), and a parent's residence is no
  field of a request. So the floor reaches a return with no split income too, as B − C. The odd result is the law's: the
  advances are out of the base where the regular computation governs and back in through B where the floor does. B is
  the lesser of the benefit deemed paid and the advances s. 117(2.1)(b) attributes (a couple's together), known once the
  year's returns give the benefit, so the engine files the year again with each B on the returns paying foreign
  non-business-income tax or with a positive minimum amount (for a living taxpayer, below), until the B each return
  carries is the one it gives. Where the s. 20(12) deduction is the electing engine's (CREDIT_FIRST), a larger B covers
  more foreign tax, so less is deducted, net income rises and, in the benefit's phase-out, B falls: each round moves B
  by a fraction of the last move, well under one (the phase-out rate times the foreign share, grown by the deduction's
  own round), so the rounds close on the law's fixed point, the B the return as filed gives. Where the lines' rounding
  leaves them alternating between two B a cent apart, the year is filed with the lesser, the lesser credit and so the
  tax payable (as `REFUND_KEPT_NOT_SETTLED`'s 2-cycles are settled, shares-at-death.md); rounds that run out (10) file
  the last round's B and warn `WORKERS_BENEFIT_ADD_BACK_NOT_SETTLED`. The advances are the request's (each person's
  RC210 boxes), one source for B and line 41500 alike; the projection's, its books' at the year's end, and a later
  assessment that redetermines them reworks that year's returns with them. In the regular tax B is in tax payable on
  both sides of the floor, so it cancels there. The amount *deducted* (line 40500) is the claim ("such part ... as the
  taxpayer may claim") up to the deductible amount and no more than the tax left for it to come off, after the dividend
  tax credit and above s. 120.4(3)'s floor: a non-refundable credit gives no refund. The Act names each where it means
  it: Ontario's s. 21(2) D ("deductible by the individual for the year under subsection 126 (1)"), s. 127.54(2)(a) and
  s. 120.2(3)(c)(ii) ("amounts deductible under section 126") read the first, whatever is claimed or deducted; s.
  126(2)(c)(ii) ("deducted under subsection 126(1)") the second. Where the dividend tax credit leaves less tax than (b),
  the special foreign tax credit, the additional tax carried forward and Ontario's A follow the deductible amount, not
  the line. T2209 measures line 2 on the basic federal tax, after the dividend tax credit, and takes line 3 as line
  40500 at most: the return departs from the form there.
- **ACWB add-back in the AMT comparison (ITA ss. 117(2.1), 127.5; Ontario TA 2007 ss. 19.2(1)/(3.1), 20(9)(a), 21(3),
  21.1(2)(d))**: s. 117(2.1) adds line 41500 (B) to tax payable under Division E "except for the purposes of sections
  118 to 118.9, 120.2, 121 and Subdivision C" — Division E.1 (s. 127.5) is not excepted. Thus s. 127.5 compares the net
  minimum tax payable against regular Division E tax *including* B: the additional minimum tax is
  `(netMinimumTaxPayable − regularTax − B).atLeastZero()`, so when `regularTax + B < netMinimumTaxPayable` line 41700
  holds `netMinimumTaxPayable − B` (line 42000 = line 41700 + line 41500 = `netMinimumTaxPayable`, avoiding a double
  charge of B) and Ontario's s. 19.2(3.1) additional tax is reduced by B's share; when
  `regularTax < netMinimumTaxPayable <= regularTax + B`, s. 127.5 does not apply, keeping Ontario Tax Reduction (s.
  20(9)(a)), LIFT (s. 21.1(2)(d)) and the regular s. 21(2) foreign tax credit intact. Form T691 Part 5 and the T1
  General (which carry T691 line 67930 to line 41700 without subtracting line 41500, and then add line 41500 into line
  42000) depart from s. 117(2.1) and s. 127.5; the engine follows the Act. Because s. 117(2.1) explicitly excepts s.
         120.2, T691 Part 7's `additionalTaxes` carryover continues to exclude B.
- **AMT additional tax carryover (s. 120.2(3))**: Computed without regard to whether s. 127.5 actually applied (unlike
  T691 Part 7) and subtracts only 2/3 of the special foreign tax credit's excess over deductible s. 126 credit (where s.
  127.5 subtracts all of it). Thus a return claiming less than deductible foreign tax credit, or with a large special
  foreign tax credit, can owe no AMT yet still generate a carryover. Kept as written.
- **Minimum tax carryover in the year of death (s. 120.2(1)(b)(ii), s. 127.55(c))**: s. 127.55(c) says only that
  "Section 127.5 does not apply" to an individual for the year they die; s. 127.51's minimum amount is still determined,
  and s. 120.2(1)(b)(ii) deducts it from what line 40427 may take, as T691 Part 8 does (Parts 1 and 2 completed to apply
  a carryover, so the return shows Part 1's lines; the minimum tax and Part 7's additional taxes stay nil). A final
  return with large adjusted taxable income (gifted securities' gains, s. 127.52(1)(d.1)) can so deduct little or none
  of its carryover.
- **Gifts carried back and minimum tax (s. 127.531(c), s. 120.2(1)(b)(ii), (3), s. 127.55(c))**: The year before a death
  can have minimum tax (s. 127.55(c) exempts only "the taxation year in which the individual dies"). A claim of gifts
  carried back to it cuts its regular tax by the credit but its minimum amount by only 4/5 of it (s. 127.531(c): "4/5 of
  the amount that was claimed under section 118.1"), so where minimum tax binds, its additional tax (s. 120.2(3)) rises
  by up to a fifth of the credit and more is carried into the year of death, which pays no minimum tax and deducts it
  down to the minimum amount s. 127.51 still gives (s. 120.2(1)(b)(ii); s. 127.55(c) switches off only s. 127.5). The
  year of death's tax can so fall too while its claims are held (one that takes gifts the year of death claimed cuts its
  claims instead, and its tax can rise): the refund counts the fall, and the year of death is filed again. Where the
  credit is more than the regular tax (a loss carried back with it can leave little), it takes the regular tax only to
  nil but the minimum amount down by the whole 4/5, so the additional tax falls and less is carried in: a line 40427
  claim is held to the carryover the years leave reassessed for the gifts and the losses together (s. 120.2(1)(a): "not
  deducted ... for a taxation year preceding the particular year"), never to what the losses alone would leave.
- **Ontario projected-year bracket overlap (s. 6(1), s. 23(1))**: Ontario indexes its first two brackets but not
  `$150,000` or `$220,000`. At 2% inflation, the 11.16% bracket passes `$150,000` around 2043, making that band empty
  and taxing income between `$150,000` and the indexed threshold at both 9.15% and 12.16% (`21.31%` before surtax). Kept
  as written.
- **Ontario tax reduction on December 31 deaths (s. 20(2))**: "Resides with a cohabiting spouse ... on December 31"
  covers any part of the day, so a December 31 death keeps s. 20(2) active (assigning dependants to the higher income's
  return; at equal incomes, neither spouse includes any dependant, including a transferring disabled spouse).
- **s. 118(4)(c) entitlement bar and Ontario s. 9(3)/(4) independent choice**: Claiming (b) for one dependant ends
  entitlement to (b) for other dependants (s. 118(4)(a)), freeing them for (d) and Ontario C; claiming (b) for a parent
  still bars Ontario C for an infirm child if entitled to (b) for them. Because Ontario ss. 9(3)/(4) require only
  *entitlement* under federal (a)/(b), a taxpayer may take Ontario's higher credit independently of their federal choice
  (including on a separate rights-or-things return).
- **Child care eligible child (s. 63(3)(b))**: "A child dependent on the taxpayer" carries no age cap of its own, so an
  infirm adult `GRANDCHILD`, `BROTHER_OR_SISTER`, or `NIECE_OR_NEPHEW` within the BPA income cap qualifies (not parents,
  grandparents, uncles, or aunts).
- **CPP s. 19(d) death-year oddity**: In the year a retirement pension starts and the contributor dies, s. 19(d)(i)(B)
  subtracts post-death months from months already truncated at death, leaving nil basic exemption for a January start
  and June death. Kept as written.
- **Schedule 2 / tuition room with split income and s. 118.8 C(a)**: Federal s. 118.8 C(a) names s. 118.3 whole (so a
  spouse's own disability credit lowers C *and* transfers in B), and s. 120.4(3)'s TOSI floor applies to tuition rooms
  and Schedule 2 alike (unlike CRA's Schedule 2 / ON(S2)).
- **Ontario surtax and TOSI floor (ss. 12.1(4), 16(2))**: Ontario surtax excludes s. 12.1 TOSI tax; Ontario's TOSI floor
  allows only the split dividends' credit and disability credits, stopping tax reduction, LIFT, and other foreign tax
  credits at the floor.
- **Pension splitting (s. 60.03)**: Each spouse may file a T1032 (s. 60.03(3) per pensioner, unlike CRA's one-per-couple
  note). Under 65, only `pensionPlanIncome` (RPP annuity or death-consequence RRIF, not rolled-over RRIF) is split;
  RRIF/LIF payments sit on line 11500 from 65 and line 13000 before (T4040 Chart 5).
- **Separate return s. 118(1)(a)/(b) entitlements**: s. 70(2)(c) grants the taxpayer's *entitlements*, so a separate
  return may claim (a) even if the final return claimed (b) or ground (a) to nil, and may claim (b) if the final return
  did not claim (a).
- **The separate return's credits (s. 70(2)(b), (c), s. 118.93)**: paragraph (b) fixes the separate return's income
  alone ("that other person's only income for the year were the value of the rights or things"); paragraph (c) gives
  that person "the deductions to which the taxpayer was entitled under sections ... 118 to 118.7 ... in computing the
  taxpayer's ... tax payable": the taxpayer's own entitlement, each credit worked on the taxpayer's facts as the final
  return has them (the rights or things, elected out, no income of the taxpayer's), not its formula run again on the
  other person's income. s. 118.93 then holds the total claimed on the returns under s. 118(3), (10) and 118.01 to 118.7
  to "the total that could be deducted ... if no separate returns were filed" (the rights or things back in income for
  each of its terms); Ontario's s. 8 para. 11 the same for its s. 9 credits, s. 70(2) applying "for the purposes of this
  Act". So s. 118.2's amount is one, A × [(B − C) + D] with C on the final return's income, the two returns together
  held to one return's (C on the final return's income plus the rights or things); s. 118(10)'s is the lesser of its
  amount and the final return's employment income, on each return whatever the other claims, held with the other listed
  lines to one return's total; s. 118(3)'s is the deceased's eligible pension income's. s. 118.1's gifts are within s.
  118.93's "118.01 to 118.7" and (c)'s list: the separate return's "total gifts" (s. 118.1(1) (a)(ii), all of the income
  in the year of death) is on the taxpayer's income for the year as the final return has it, the rights or things being
  the other person's income (s. 70(2)(b)), and s. 118.1(3) D (b)(ii)'s amount taxable the taxpayer's too; the two
  returns' gifts credits together held to one return's, its limit on the combined income: a final return of $2,000 of
  interest beside $50,000 of salary owed claims at most $2,000 of gifts on the separate return
  (`separate-return-gifts-on-the-deceaseds-income`, its federal tax $4,146.72 after a $550.00 gifts credit). CRA's page
  on a deceased's gifts says otherwise ("The amount that can be claimed on a return cannot be more than net income
  reported on that return", CRA_DECEASED_DONATIONS_GIFTS, page modified 2026-01-20): the engine follows the Act, which
  would let that return claim $16,299.02 and its federal tax be nil; a departure from CRA's practice as the other
  separate-return lines' are. s. 114.2 does for s. 110's deductions what s. 118.93 does for the credits, one pool for
  the returns together. s. 118(1) and (2) are in neither section: the basic personal amount, the spouse and dependant
  amounts and the age amount, their income tests on the final return's income, go in full on each return. Settled by
  independent readings given only the Act, two to one (2026-12-11; the adjudicator with the majority): (b) settles only
  the income the separate return is taxed on, and (c)'s relative clause, "to which the taxpayer was entitled ... in
  computing the taxpayer's taxable income or tax payable", says whose deduction (a deduction under s. 118 on is an
  amount in this Act) and in which computation. Not held: each income-measured credit worked on the separate return's
  own income (s. 118.2's C on 3% of the rights or things, s. 118(10) on them, s. 118.1's limit on them), the reading
  first built and the dissent's, which is also CRA's guide's for the pension and employment amounts and its page's for
  gifts: it runs the formula again on the other person's income where (c) carries over what the taxpayer was entitled
  to, and reads s. 118.93 and s. 114.2, which treat each listed credit and deduction as one pool the returns share up to
  one return's figure, as caps on amounts each return works out afresh. So a separate return of salary owed beside a
  final return with no employment income has no Canada employment amount.
- **s. 118.93's one total (ITA s. 118.93; Taxation Act, 2007 s. 8 para. 11)**: "the total of all deductions claimed in
  all those returns under any of [the listed provisions] shall not exceed the total that could be deducted under those
  provisions" if no separate returns were filed: one total across all the listed provisions together, each return's line
  within the deceased's own entitlement (The separate return's credits), not a cap on each line. Not taken: each line
  held to what one return could claim of it. Settled by independent readings given only the Act, both readers
  (2026-12-12).
- **The separate return's tuition room (ITA ss. 70(2)(c), 118.61(2)(b), 118.93; Taxation Act, 2007 s. 9(14)(a))**: ss.
  118.5 and 118.61 are within s. 70(2)(c)'s "sections 110, 118 to 118.7 and 118.9", so by the settled reading of (c) the
  separate return's tuition room is the taxpayer's — the final return's s. 118.61(2)(b) (and Ontario s. 9(14)(a)) room —
  rather than the room left by the separate return's own tax. Not taken: working the tuition room on the separate
  return's own taxable income.
- **Line 31000 and ON428 line 58280 on a separate return (ITA ss. 70(2)(c), 118.7 B(c), 118.93; Taxation Act, 2007 s.
  9(9), s. 8 para. 11)**: self-employed base CPP contributions (line 31000 / ON428 line 58280) are part of s. 118.7 / s.
  9(9), so they share one s. 118.93 / s. 8 para. 11 cap with employment CPP (30800 / 58240) and EI premiums (31200 /
  58300) through `SeparateReturnClaims.cppEiAmounts` and `provincialCppEiAmounts`, allocated in T1/ON428 order (30800 →
         31000 → 31200).
- **Separate return readings on reassessment, s. 118.8, and s. 111(2)**: (i) A s. 152(6) reassessment of a year of death
  keeps the final and separate returns' s. 118.93 claims the request gives as filed (not taken: re-optimizing or
  re-splitting the two returns on carry-back); the lines it leaves out are filled again by the same convention, within
  the total as reassessed. (ii) A surviving spouse's Schedule 2 transfer (s. 118.8 B and C; Ontario s. 9(17)) reads the
  deceased's final return with its listed lines as filed (not taken: reading the deceased's full unsplit entitlement).
  (iii) s. 118.93's one-return total ("the total that could be deducted ... if no separate returns were filed") is
  worked with the s. 111(2) own-year net capital loss claim the final return made (not taken: re-optimizing the s.
  111(2) claim on one return's combined income).
- **Ontario foreign tax credit `C / I` ratio under minimum tax (Taxation Act, 2007 s. 21(3), (4); ITA ss. 126(6),
  127.54(1)–(2))**: Under federal minimum tax, D = `specialCredit × (C / I)`, where C includes U.S. state tax on U.S.
  social security benefits (s. 21(4) para. 1, ITA s. 126(6)) while I (ITA s. 127.54(1) foreign taxes without "2/3 of")
  excludes that state tax. When `C > I > 0`, D can exceed C and A = `max(C − D, 0)` is floored at nil. Where `I == 0`
  with `C > 0` (only U.S. state tax on U.S. social security paid under minimum tax), s. 21(3)'s words give no defined
  ratio; the ratio is taken as 1 (`D = specialCredit = federalAllowed`), matching s. 21(2) and preventing Ontario from
  double-crediting tax already credited federally under s. 127.54(2)(a). Not taken: `D = 0` (double credit) or `D = C`
  (denying Ontario credit when `0 < federalAllowed < C`).
- **The same medical expenses on both returns (s. 70(2)(a), (c), s. 118.2(1) B, s. 118.93)**: the separate return takes
  over "the deductions to which the taxpayer was entitled ... in computing the taxpayer's ... tax payable" (s.
  70(2)(c)): the deceased's own computation, in which the deceased is never "any other taxpayer" (s. 118.2(1) B(c)), so
  the same expenses support an amount under s. 118.2 on the final return and on the separate return, s. 118.93's one
  total being the Act's rule against claiming twice, by what is "claimed". Not taken: the separate return, filed "as if
  the taxpayer were another person" (s. 70(2)(a)), is "any other taxpayer", so an expense used on one return is spent
  for the other (the reading `separate-return-listed-credits-held-together`'s first hand check, 2026-12-11, worked).
  Settled by independent readings given only the Act, two to one (2026-12-12).
- **Ontario's LIFT credit on the separate return (Taxation Act, 2007 s. 21.1; ITA s. 70(2), s. 122.6)**: (i) s.
  21.1(3.1) lets "an individual who is an eligible individual for a taxation year" deduct it, and s. 21.1(2) excludes no
  separate return; s. 8 para. 11 holds together only "amounts claimed in the returns under subsections 9 (9) ... (21)
  and (22)", and s. 21.1 is not among them; where the Act shuts a s. 70(2) return out it says so (s. 24(5): "combined
  income ... shall not include income that is reported in a return filed as a result of an election made under
  subsection 70 (2)"; s. 84(2)(a): "the person's claim is in a return filed pursuant to an election under subsection 70
  (2)"). So the credit is claimed on the separate return as on the final return, nothing holding the two together. (ii)
  The separate return is filed "as if (a) the taxpayer were another person; (b) that other person's only income for the
  year were the value of the rights or things", so D's "employment income for the year" and E's "personal adjusted
  income" and "adjusted income" read the separate return's own income, not the final return's. (iii) s. 21.1(4)'s
  "adjusted income" is the one "determined for the purposes of subdivision A.1 of Division E of Part I of the Federal
  Act", s. 122.6's: "the income for the year of the individual or of the person who was the individual's cohabiting
  spouse or common-law partner at the end of the year". s. 70(2)(a) to (c) change who files, the income and the
  deductions, not the deceased's other circumstances (residence, a spouse), which s. 21.1's own tests read; so a
  cohabiting spouse at the end of the year, where the deceased has one, counts beside the separate return's income
  alone. Close: the alternative not taken is that "another person" has no spouse, so only the separate return's income
  counts. Settled by independent readings, both readers agreeing. What the engine does: the separate return takes the
  credit on its own employment income and income (`OntarioLiftCredit`, `rightsOrThingsProvincial.liftCredit`), within
  its own Ontario tax; a spouse's income is read on a return only where the two are cohabiting spouses at the end of the
  year, which the engine holds no one dying in the year is (s. 122.6 deems no deceased a spouse at the year's end, where
  s. 122.7(12)(c) does for the workers benefit alone), so neither of a deceased's returns counts one and (iii) moves no
  figure: salary owed $30,000 on the separate return, $5,000 of interest on the final return, a spouse with $60,000, a
  death on December 31, 2026: D the lesser of $875 and 5.05% × $30,000, $875; E nil (no spouse counted, the separate
  return's $30,000 below $32,500); the credit $875, held to the separate return's Ontario tax before it.
- **The supplement's D (s. 122.51(2))**: the payment is deemed only "Where a return of income (other than a return of
  income filed under subsection 70(2) ...) is filed", and D is "the total of all amounts each of which is the amount
  determined by the formula in subsection 118.2(1) for the purpose of computing the individual's tax payable under this
  Part for a taxation year that ends in the calendar year". So: one amount a taxation year, and the s. 70(2) return is a
  separate return for the same year, of a deemed other person, not a further taxation year of the individual's, so its
  line 33200 is never added; and the amount the formula determines, not what a return claims: s. 118.93 limits
  "deductions claimed", never what the formula determines, so where the final return claims less than its formula amount
  (held to one return's total, or claiming none because it has no tax) D is still the formula amount on the final
  return's own facts, its line 23600 (`MedicalExpenseSupplement.formulaAmount`). A departure from the Federal Worksheet,
  whose line for D reads line 33200 as claimed: the form gives the shape, the Act the figure; the worksheet's
  `medicalExpenses` holds the formula amount. Where nothing holds line 33200 to a claim (every return but a final return
  beside a separate return; only `finalReturnClaims` and s. 118.93's split cap the line), the two are the same. Not
  taken: D as the lines claimed on both returns (25% of $4,911.00, $1,227.75, in
  `separate-return-listed-credits-held-together`), or the final return's line 33200 as claimed ($660.00 on a $2,640.00
  claim); the supplement there is 25% of $3,000 − 3% × $7,000, $697.50, whatever the split. Settled by independent
  readings given only the Act, both readers (2026-12-12).
- **Gifted securities and current-year capital losses under AMT (ss. 3(b), 127.52(1)(d), (d.1))**: Because s. 127.52(1)
  recomputes taxable income under s. 3 as if ss. 38(a) and (b) were 1/1 and s. 38(a.1) were 3/10, 30% of
  `giftedSecuritiesCapitalGains` nets against 100% of a current-year regular net capital loss in s. 3(b) (floored at
  nil), unlike Form T691 Part 1 lines 15–26 which enter nil on line 23 for a regular net loss before adding line 26.
- **s. 164(6)(f)'s caps**: (f) bars any deduction in an earlier year "in respect of" the elected losses, through s.
  111(1)(b) and (1)(a) alike, but the Act orders nothing within one year's totals (s. 3(b) nets the year's gains and
  losses at once, s. 111(3)(b) orders only between years, s. 111(8)'s A = E − F is an aggregate), and the portion
  claimed is the representative's ("such portion as the taxpayer may claim", s. 111(1)). The reading held, settled by an
  independent reading: the earlier years take, through each channel, no more than they could have without the election.
  The year's gains meet the deceased's own losses first (so O is the loss without the election), and in the claim of the
  year of death the elected part is claimed first (so the own part of the claim, o = c − (N − O), is what the
  non-capital loss worked out again deducts): any other split would let the election enlarge an earlier year's
  deduction. Not held: the elected losses first against the gains (the own losses left past the gains would then be
  larger, $30,000 rather than $10,000 where own losses of $40,000 meet gains of $30,000 beside $20,000 elected, so the
  election would send more of them back than could go without it); and a proration of the loss and the claim between the
  two kinds (no words of the Act apportion within the year, and it too lets the election enlarge what goes back).
- **Meals at half and the incomes ss. 63 and 118.2 read (ITA s. 67.1(1))**: s. 67.1(1) deems an amount paid for food,
  beverages or entertainment to be 50% "for the purposes of this Act, other than sections 62, 63, 118.01 and 118.2". The
  four sections each count amounts paid themselves (a move's meals, child care expenses, adoption expenses, medical
  expenses), and the words keep those amounts whole there. They don't make a second income from a business: s. 63(3)'s
  "earned income" takes the taxpayer's "incomes ... from all businesses carried on", and s. 63(2) and s. 118.2(1) C the
  "income for the year", each an amount the Act computes once, under s. 9 and s. 3, with s. 67.1(1) applied; neither
  section asks for it to be computed again. So line 9946, with line 8523 at its deemed amount, is the income both read,
  as Form T778 and the return's line 23600 have it. The other reading (the business's income worked with its meals whole
  wherever s. 63 or s. 118.2 reads an income) was not held: it would give a taxpayer two incomes from one business in
  one year on words that speak of "an amount paid", not of income. An independent reading (2026-12-14) came to the same:
  what the four sections share is that each lets food or living costs be claimed in its own right (s. 62(3)(a), (c); s.
  63(3) "child care expense"; s. 118.01(1) "eligible adoption expense" (c); s. 118.2(2)(h)), which explains the list,
  where an income test doesn't (s. 118.01 has none, and the Act's other income-tested provisions aren't on it).

## Conventions

- **s. 118.93's one total (s. 118.93, s. 70(2)(c); Taxation Act, 2007 s. 8 para. 11)**: the law leaves the split of the
  listed credits between the returns to the legal representative, within the deceased's entitlement on each line and one
  total: "the total of all deductions claimed in all those returns under ... sections 118.01 to 118.7" (the gifts' s.
  118.1 among them) at most "the total that could be deducted ... if no separate returns were filed". A convention, the
  request's default, where the request gives either return's claims (`finalReturnClaims`, `rightsOrThingsReturn.claims`;
  a return's claims absent beside the other's given is every line left out): there is one total and no other room. (i)
  The claims given, on either return, the gifts claims among them (the person's `giftsClaimed`, the separate return's
  `giftsClaimed`), stand as given, refused only where the claims given by themselves pass the total (or a line passes
  the deceased's own entitlement on its return). (ii) The final return's listed lines left out (lines 33200, 31600,
  31800, 31260, 31400, the CPP and EI amounts, 31300, 31270, in that order) are then claimed, each up to the deceased's
  own entitlement on the final return and, but line 33200, one return's amount of it, within what the total leaves after
  every claim given on both returns and the tuition the final return claims (lines 32300 and 32400); in it, each gifts
  claim counts at what it deducts (a claim given past line 9's limit deducts to the limit: the final return's of the
  deceased's own gifts, the separate return's of what the final return's leave, each up to the final return's net
  income), the final return's left out at the most it can claim and the separate return's left out at none. The tuition
  counted is what the final return claims beside the lines so filled; where it then claims more (its tax left for it),
  the lines are filled again beside the tuition it claims with none of them, which no fill of them can raise. (iii) The
  separate return's lines left out take the rest: its gifts claim left out first (the gifts the final return leaves, at
  most what the total then leaves, federally and in the province, and within the gifts' own cap: Gifts claimed at a
  death; those are its bounds, and within them the claim is the calculator's election, found by a search, not the most
  the bounds allow: what the separate return's federal tax can use before its listed lines' credits, raised where the
  gifts it leaves are lost to the least claim leaving the household's tax least, the least cent at it, the final
  return's lines standing as filled, so a raise past what the total leaves isn't made even where filling them again
  beside it would leave less tax; a claim a few cents apart can file as well, $1,361.78 claimed of $1,361.80 available
  leaving $0.04 for line 33200 in one case drawn, either figure lawful; the response reports it as an election, "ITA s.
  70(2), Schedule 9 line 34000", written into the request returned, and the pure calculator asks for it where the year
  has gifts), then its listed lines in the order line 33200, 31600, 31800, 31260, 31400, the CPP and EI amounts (lines
  30800, 31000 and 31200), 31300, 31270, each at most the deceased's own entitlement on the line, worked on the final
  return's figures whatever the final return claims of it (s. 70(2)(c); Readings, The separate return's credits: the
  Canada employment amount the lesser of its amount and the final return's employment income), and, but line 33200, one
  return's amount of it. The separate return's tuition lines left out are nil: the tuition stays as the final return
  claims it, its unused part carried forward; counted in the total and in the final return's claims alike, it leaves the
  other lines only what one return's tuition claim passes the final return's. The province's the same with its own lines
  and total (it has no line 31260 or 31270). The total: every amount under s. 118(3) and (10) and ss. 118.01 to 118.7
  the deceased could deduct on one return with the rights or things in its income, each line claimed in full, the
  tuition amounts (s. 118.5, s. 118.61) among them, and the gifts' credit room the gifts claims leave: s. 118.93 totals
  the deductions claimed, the credits, so what one return's gifts credit (the gifts the deceased's one return could
  claim, up to its income: their own and the household's the other's return leaves, as the refusal counts them, and
  where two die in the year and each files a separate return, less what the separate return filed first takes of the
  household's by its gifts claim given: a gift is deducted once, s. 118.1(1)) passes the credit of both returns' gifts
  (each counted as (ii) or (iii) does) is room for the other lines, whose credits are their amounts at the lowest rate:
  that credit at the lowest rate (14% and 5.05% for 2026), Ontario's on its s. 9(21) gifts the same. Credits are
  compared unrounded (an amount times its rate, the gifts' credits as s. 118.1(3) and Ontario's s. 9(21) work them) with
  the total's room unrounded, and an amount is rounded down to the cent once, where it is converted from a credit; a
  room below nil (the claims counted passing one return's gifts credit) lowers the total. Where the request leaves the
  final return's gifts claim out, the claims written back into the request (the response's `elections`) give its lines
  as the convention filled them, so the request returned files the same: the gifts claim written as it claimed them
  would count at that, not at the most it can claim. So a gifts claim given below what one return could claim frees room
  in the total for the final return's lines left out first, then the separate return's. That is how the calculator's own
  split fills the separate return (`FinalReturnClaims.LEAST_TAX`), so a final return's claims given alone leave the
  separate return what the chosen split would. Why one total: claimed in full alone was no default, the final return's
  line 33200 (on 3% of its own, lower income) passing one return's total where the province has no other listed line to
  absorb it, and the request so read refused; and a fill of the final return that set aside the separate return's claims
  given refused a lawful request (2026-12-12). Not taken: only the separate return's lines left out take what the gifts
  free (the final return's held to the listed lines' total), which claims less than the total allows where the final
  return's own entitlement is the larger; each line what one return's leaves of it, which claims less than the total
  allows where the deceased's line 33200 passes one return's (beside a final return claiming none, $4,111.00 of a
  $4,911.00 total, `separate-return-rest-beside-final-claims-given`: line 33200 $2,790.00, the Canada employment amount
  $1,471.00, the CPP and EI amounts $650.00); and the Canada employment amount held across the two returns to one
  return's, a line-by-line hold s. 118.93 doesn't make. Worked:

  - The final return's lines left out within the total (FinalReturnClaimsTest): Alex, 50, $10,000 of interest, $10,000
    of medical expenses, $40,000 owed, the final return's claims given with every line left out: one return's total
    $10,001 federally (line 33200 $8,500 on 3% of $50,000, line 31260 $1,501), Ontario's $8,500; the final return's own
    line 33200 $9,700 (3% of $10,000): it claims $9,700 federally (within $10,001) and $8,500 in Ontario, the separate
    return $301 on its line 33200 and nil in Ontario.
  - The separate return's claims given alone (`separate-return-claims-given-final-return-left-out`: its line 33200 given
    nil): the final return claims line 33200 $2,790.00, the Canada employment amount $1,471.00 and $650.00 of the CPP
    and EI amounts, the total $4,911.00; not every line in full, $5,061.00, past it. Its line 33200 given $500
    (`separate-return-given-line-before-the-final-returns-left-out`): the $500 stands, the final return's lines take the
    $4,411.00 left, the CPP and EI amounts $150.00 (Ontario $2,940.00 left, $150.00).
  - The gifts' room (`separate-return-gifts-room-for-the-listed-lines`): Alex, $20,000 of interest, $100,000 owed,
    $6,000 of medical expenses, $2,000 of gifts, the separate return's gifts given $500: one return's gifts credit $550
    less the separate return's $115 leaves $435, $3,107.14 at 14%, which its line 33200 claims beside the final return's
    $4,611 (Ontario's $167.40, $3,314.85 at 5.05%), $635.88 less tax than with the gifts apart. The separate return's
    gifts left out and the final return's given nil (FinalReturnClaimsTest): the final return's line 33200 takes its own
    $5,400 (of $4,611 + $3,928.57; Ontario $4,177.82), the separate return's gifts the $941.12 Ontario's total then
    leaves (federally $1,619.10).
  - The tuition (FinalReturnClaimsTest): Sam, 71, $40,000 of salary (none pensionable), $3,000 of medical expenses, a
    $2,000 tuition carry-forward, $10,000 owed, the final return's line 33200 given nil and the separate return's $500:
    one return's $5,001 ($1,500 + $1,501 + $2,000) less the final return's $3,501 ($1,501 + $2,000) less the $500 leaves
    $1,000, the separate return's line 31260.
- **The year's own net capital loss (s. 111(2); `LossCarryBack.MOST_TAX_A_DOLLAR_FIRST`)**: left out in the year of
  death or the year before, the claim is chosen with the T1A's net capital lines: the year itself is one more
  destination beside the preceding years filed, each step the one giving the household back the most tax a dollar of the
  loss it deducts, as much as it deducts (the year: up to the room the preceding years' balances leave it; of two giving
  as much, the earlier year); what no destination gives tax back for, the year claims up to that room. With the T1A's
  net capital lines given (or no preceding year filed), the year claims what the lines leave, up to its room: a claim
  chosen never takes from lines given. A planner's convention (the coordinator, 2026-12-11, on the design's review): the
  law leaves the portion to the taxpayer. The alternative, what the search leaves unclaimed, never does better: in the
  year of death what is left is lost, and in the year before a claim now saves at least what the same loss saves a year
  later. Without a choice made, the pure engine refuses a return leaving the claim out where the year has a loss
  (`ElectionNotGiven`, as the other claims of losses). The preceding years' lines are held to s. 164(6)(f)'s cap
  (Readings): the search distributes the year's whole loss, the preceding years taking in all no more than O.

- **Household claims search and tie-breaking**: Searches household claims within each s. 70(2) election on combined
  federal + Ontario tax (including separate rights-or-things returns) less the payments the returns deem (The payments
  the returns deem, below): lowest tax before gifts, then lowest with gifts, then highest federal lines
  `30300 + 30400 + 30425`, then fewest s. 118(4)(b) separate-return agreements, then request order of people and
  dependants. `supportsSpouse` (plan `supporterIds`) must be explicitly true to claim line 30300.

- **Pension split stability** (`PensionSplitting.LEAST_TAX`, T1032, s. 60.03): the split that leaves the couple the
  least tax after the household's claims and before ungiven gifts (`HouseholdClaims.BeforeGifts`, less the payments the
  returns deem: the workers benefit, `Schedule6.couple`, the supplement, `MedicalExpenseSupplement.couple`, and each
  province's refundable credits; the owner's decision, 2026-12-08, for the workers benefit: matches
  `HouseholdClaims.leastTax`'s first ranking key `Score.beforeGifts`, so the way of claiming chosen at the split found
  attains the searched minimum; ungiven gifts carry forward five years under s. 118.1(1) and don't move the split; the
  alternative, total tax with ungiven gifts, would disagree with the claims' order unless that order changed for every
  household). The losses of other years, the minimum tax carryover and the s. 20(12) deduction are each return's own
  rules, chosen as the split moves. With `splitPensionDeductionLastYear` given, the split nearest last year's within
  `NEAR_THE_LEAST` ($0.05) of the least (the cent at which the couple's tax falls to that level from last year's split,
  by bracketed Illinois over cents: `Root.reaching`), so refunds and instalments don't swing from year to year.

  - **The method.** The couple's tax `g_c(s)` under a fixed way of claiming `c` moves at the receiver's marginal rate
    less the giver's (plus cross-return claim slopes), so it is convex wherever no rate falls and no claim jumps. Where
    nothing in the household's claims couples the two returns across `[0, maxSplit]`
    (`HouseholdClaims.independentClaims`: no separate return, no claimable dependants, no infirm spouse, no given gifts
    or provincial claim, nil spouse amount and nil Schedule 2 transfer each way over the range, no provincial credit
    reading the partner's income), the split is searched on the two returns directly — with `Claims.NONE` when neither
    spouse has medical expenses, or with pre-computed medical expenses (`PensionSplitPieces.ofIndependent`, 2 filings
    per split) when medical expenses are the only claim. Otherwise, the union of fileable ways (`HouseholdClaims.ways`)
    at both ends of the range is searched together in one multi-branch
    `PensionSplitSearch.lowest(List<Branch>, WorkingMoney)` call sharing a global ceiling, a per-split
    `HouseholdClaims.Context` cache, and left-edge tie-breaking across ways; a way that can't hold the least costs only
    its pieces' endpoints. With a s. 70(2) separate return of rights or things elected, `bestSplitWithSeparateReturn`
    evaluates each split through the s. 118.93 options before ungiven gifts (less CWB) so combined-income medical
    threshold moves are captured (`medical-expenses-with-the-separate-return`). Each cut is the first whole cent past a
    level on a return's or couple's line, the lines deciding it and a guess only where it is looked for: interpolated
    between the cents filed either side, or guided (`RateChange.Guide` / `PensionSplitPieces.CoupleChange.Guide`), else
    extrapolated, halved where no guess can be made. Each piece is searched by `common.solver.Convex`, lowest ends first
    under the global ceiling.
  - **The cuts.** Own-return falls (`T1Return.rateFalls`, `ProvincialTax.rateFalls`): federal OAS recovery taking all
    benefits (s. 180.2(2), line 23400); federal age amount at nil (s. 118(2), line 23600 through the recovery: a giver
    of 70 at line 23400 $130,000 crosses at a split of $19,976.26, not $16,980); enhanced basic personal amount's
    phase-out end where deductions take line 26000 below line 23600 (s. 118(1)(c)); federal and provincial medical
    expense 3% cap and nil (s. 118.2(1), Taxation Act, 2007 s. 9(20), F3); federal top-up tax credit crossing nil (s.
    118(11), F4); federal minimum tax carryover room passing nil (s. 120.2(1)(b)); Ontario health premium ramp tops (s.
    24(2), on combined income, s. 24(0.1)), age amount at nil (s. 9(8)), tax reduction end (s. 20(1), (3)), LIFT at nil
    (s. 21.1(3.1)), and carryover room passing nil (s. 15(1)(a), s. 19.1); plus federal regular rate rises when
    carryover or positive minimum amount makes them Ontario falls; and minimum tax crossings
    (`T1Return.minimumAmountKinks`). Couple-level with-claims cuts (`PensionSplitPieces.CoupleChange`, ordered in four
    phases `JUMP`, `CLAIM`, `CLAIM_INNER`, `BALANCE`): F1 spouse amount at nil, infirm spouse caregiver excess
    start/threshold/nil (s. 118(1)(a), (d), (e)), and provincial spouse-vs-eligible-dependant switch (Ontario s. 9(3),
    (4)); F2 federal and Ontario Schedule 2 transfers at nil (s. 118.8, Ontario s. 9(17)), s. 118.81 tuition transfer at
    nil, and disabled-spouse dependant jump (Ontario s. 20(7)); F4 top-up credit; F5 Ontario dependants' equal-income
    jump (s. 20(2), isolating the equal-income cent); F6 Ontario LIFT family test at nil (s. 21.1(3.1)) and CARE
    child-care partner income; CWB basic/disability nil; and balance cuts for Ontario tax reduction with actual
    dependants and carryover/basic tax passing nil.
  - **Claims held to what the tax leaves.** Every credit sized to the tax the others leave gives a fall where that room
    passes nil: the federal carryover, Ontario's carryover credit and the foreign tax credits (ungiven gifts aren't in
    the split's objective). The other caps give none: LIFT, the tax reduction, s. 120.4(3)'s floor on split income, the
    loss pools, s. 118.1(1)'s 75% limit and the OAS recovery's cap. Convex with no cut: the brackets, the surtax (s.
    16), taxes floored at nil, the pension credit (s. 118(3)), the dividend credits, the loss pools, the gift tiers.
  - **The s. 20(12) pieces.** `T1Return.creditFirst` claims on line 23200 the least whole cent the credits' rooms cover
    (s. 126(1)(b), the room `T·Q/y` not monotone in income in general), a fixed point, not a least, so a piece where a
    return's deduction may be positive (foreign tax over a bound of the rooms over the range) is convex only where it is
    proved so. The proof: x the return's income before the deduction, d the deduction, y the income the share is on (net
    income less the OAS recovery and the deductions of s. 126(1)(b)(ii)(A)(III)), moving at α (1, or 0.85 under the
    recovery) a dollar of `x − d`, Q = Q₀ − d the foreign income (s. 126(1)(b)(i), net of the deduction), q = Q/y, F the
    creditable tax, T the tax otherwise payable (federal and the province's together), m its rate and a = T/y its
    average, and ρ = T·q the rooms. Covered (`d + ρ ≥ F`) only grows with d (its rate `1 − a − αq(m − a) ≥ 1 − m >
    0`), so the claim is nil where covered, else the root of `d + ρ = F`, and the tax there is
    `Φ = T_all(x − d) + d − F`, `T_all` the tax before the foreign credits, its rate `m_all`. Its slope is `m_all − (1 −
    m_all)·u`, `u = αqp / (1 − a − αqp)`, `p = m − a`. When `p ≥ 0` (pension amounts fixed across the piece), p and q
    both fall as income rises, u falls, and the slope rises; rate rises of T, OAS recovery starts, and the deduction
    stopping all raise the slope. When a pension amount grows with the split (`p < 0`), cutting at the pension credit
    caps isolates the moving-pension segment to at most $2,000; on that segment rate rises, OAS recovery starts, and the
    deduction starting still raise the slope, while smooth concavity is bounded by
    `-Φ''(x) ≤ M₂ = (2 / y_least) · max(q · a_hi, v(1 − v)² · (1 + a_hi / (1 − a_hi)))` (where
    `a_hi = T(most) / y_least` and `v = min(1, q · a_hi / (1 − a_hi))`). Adding `(M₂ / 2)(x − m)² − (M₂ / 16)W²` makes
    `Φ` convex while perturbing it by at most `(M₂ / 16)W²`, so subdividing evenly (up to 16 sub-pieces) keeps each
    sub-piece's sag within $0.02 and proves Δ without falling back to $25. So each such return's tax is convex up to its
    declared noise on the piece where (`PensionSplitPieces`, `Side.deductionBound`): the share is under 1; no U.S.
    state's tax on U.S. social security benefits is credited; there is no minimum tax carryover, no split income, and
    minimum tax applies at neither end; at the lower income both credits reach their rooms before tax caps them,
    provincial tax is positive after credits, and `PersonalTax.Provincial.foreignTaxRoomFollowsTax` holds; the family is
    past the workers benefit's phase-out at every deduction; and on with-claims pieces, the deducting return's own
    claims, the partner's cross-return claims, and provincial dependants are unchanged across the piece. Each proved
    piece's noise is the couple's plus `q` times the return's own line noise (`$0.10`, or `$0.115` with claims, for
    Ontario) plus `$0.02` per deducting return (plus the sub-piece's sag when a pension amount moves). Elsewhere (a
    carryover, split income, minimum tax, a cap, the workers benefit, or moving cross-return/own claims on a deducting
    piece) the fallback stands: `Optimum.lowest` within a slope bound (`1 + 0.15 × 2q/(1 − q²)` before claims, plus
    active cross-return claim terms in `steepestWithClaims`), closed to `PensionSplitSearch.FALLBACK_MARGIN` ($25,
    owner's 2026-12-08) up to 2,000 filings; where `q ≥ 1` nothing bounds it (`PENSION_SPLIT_NOT_SETTLED`).
  - **The precision.** Each return's lines move its tax as income moves by every return's $0.0729
    (`PensionSplitSearch.RETURN_NOISE`) and its province's own (`ProvincialTax.lineNoise`; Ontario's $0.0271, $0.10 a
    return rounded up), plus with claims `$0.01` federally (`PensionSplitSearch.CLAIM_NOISE`: Schedule 2 and the 3%
    medical threshold) and `ProvincialTax.claimLineNoise` (Ontario's $0.005, doubled under the tax reduction -> $0.115 a
    return): ε = $0.20 (Δ = 6ε = $1.20) on the no-claims fast path and ε = $0.23 (Δ = 6ε = $1.38) with claims (for an
    Ontario couple; separate returns add one `RETURN_NOISE`). The promise: the chosen split's tax before ungiven gifts
    (less CWB) is at most Δ over every cent's under every way of claiming. Shares at death reads the couple's Δ through
    `PersonalTaxCalculator.pensionSplitMargin` ($1.38 for Ontario).
  - **The tie rule** (the owner's): of the cents filed across all ways, the smallest within a cent of the least filed,
    the pieces taken from the left, a piece skipped only where it is proved above that less Δ. On each piece that can
    improve the edge, the left is proved by an outer point (over the window by more than 2ε) and narrowed to the cent.
    So a flat least gives its first cent within a cent (`pension-plan-income-under-65` splits $19,992.78 under the $1.38
    with-claims promise).
  - **The guard.** `PensionSplitConvexityTest` draws couples across what `f` reads — both before claims and with
    household claims across all ways (including spouse/caregiver claims, Schedule 2, s. 118.81 tuition, medical, top-up
    credit, dependants, LIFT, and s. 20(12) including moving pension amounts) — and checks every piece convex up to 2ε
    at random and spread triples: a failure is a fall missing from the list. `PensionSplitLeastTaxTest` checks every cut
    at its hand-worked cent (including F1 to F6), every cent of small ranges with and without claims, and the 80
    measured couples within Δ.
  - **Alternatives.** A grid of twentieths with slopes either side and kinks estimated between (`PiecewiseLinear`, tried
    and not kept, no longer in the code; about 26 filings a search) proved nothing and missed a dip between its points
    ($149.98 over the $72,000 ramp of the health premium). A proof from values and a slope bound alone (`Optimum.lowest`
    over every cent) can't close a flat range: about L·M / (2(m − 2ε)) filings, some 12,000 on $30,000 at a $1 margin
    and 480 at $25. The convex pieces take about 40 to 50 (docs/performance.md).
- **Separation-year spouse income**: In a separation year, pre-separation RRSP deductions are attributed by
  contributions made in the period (up to the year's deduction), and OAS recovery is prorated by OAS received in the
  period.

- **Gifts claimed at a death (s. 118.1(3), s. 118.93, Taxation Act, 2007 s. 9(21), s. 8 para. 11)**: s. 118.1(3) deducts
  "such amount as the individual claims", and Ontario's credit is on "that part of the individual's total gifts ... used
  to determine the amount deducted" under it (JJ), so a claim past what the federal tax can use still cuts the
  provincial tax; the gifts it takes are spent ("to the extent it is not otherwise included", s. 118.1(1)). A claim
  given past line 9's limit deducts to the limit ("there may be deducted"), so the couple's claims are held to the
  household's gifts, and a person's two returns' to their own and the household's, with each final return's as it files
  it: what the limit leaves undeducted is the spouse's and the separate return of rights or things' to claim, the latter
  within s. 118.93's cap. Where the year as given doesn't file (a return's claims past s. 118.93, a claim no option of
  the returns leaves), the final return's claim is read as it files with those claims read as not given: they move no
  net income, so line 9's limit is the same. Where the gifts a return leaves can still be claimed later, `LEAST_TAX`
  stops at the federal tax, keeping them for a credit at the federal rate too. Where they're lost, the least total tax
  is the least claim that leaves the provincial tax least as well. A person dying in the year, their year before in the
  request (`precedingYears`, the person filing in it), has each claim left to choose raised past the federal tax once
  the carry-back is chosen as before (s. 118.1(1) "total charitable gifts" (c)(i)(B), (C): the federal credit, the
  larger, goes first): the final return's line 34000, then the separate return of rights or things' (s. 70(2)), then the
  year before's (`giftsClaimedInYearBefore`, of the household's gifts of the year only those the person made: the
  other's pooled gift of the year can't go back, "by the individual"; its earlier ones are within the year before's own
  five years, (c)(i)(A)), each the least claim leaving the household's tax (every return's, the years reassessed with
  it) least, the least cent at it, of the gifts no later return can claim (found by `Root`'s Illinois over the cents,
  the tax being piecewise linear in the claim, settled where a cent less leaves more tax; where its 60 filings run out,
  the response warns `LOST_GIFTS_NOT_SETTLED` with how much more than the least the claim may be). The order among the
  three is a convention: the provincial credit on a gift is the same on each (11.16% past the first $200 in Ontario),
  and only the tax reduction's and the surtax's kinks make one return's last dollars worth more than another's. The
  gifts reached are the person's own and the household's where no one in the request survives the year (one who died in
  a preceding year survives no one), as the returns leave them to carry forward and, survivor or not, those expiring at
  the year's end (s. 118.1(1) "total charitable gifts": the year or the five before) that may be the person's: their own
  and the household's of the year five back, at most what expires (the returns' figure doesn't say whose, a survivor's
  own among them, so a raise past the gifts its return has is lowered to them), and for the year before's reassessment
  those of the year six before that it leaves unclaimed (within its five years and no later return's, drawn first under
  s. 118.1(2.1)); never the estate's, which its T3s may claim ((c)(ii): `carriedForward.estateGifts`), except where the
  caller has worked the estate's T3 first and names what the T3 claims (keeping that share for the T3 and counting the
  rest of the left estate gifts lost, even without a preceding year in the request), nor, with a survivor, the
  household's they carry forward: a raise that s. 118.1(2.1)'s order would draw from those is lowered by what it drew,
  and given up if it can't be. A raise the request refuses (past the gifts its return has, what the return may deduct,
  or what the year before may claim or take) is lowered to the figure the refusal names and tried again (only a
  `mayTake` refusal on the year before's line moves with a final or separate return's raise; another refusal there stops
  at once); one refused for a reason no lower claim meets is given up. That the survivor carries the pool on is s.
  118.1(1) "total charitable gifts" (c)(i)(A), read as `ownGiftsCarriedForward` reads it, the maker's status at the
  gift: a gift "made ... by the individual, or the individual's spouse or common-law partner, in the particular year or
  any of the five preceding taxation years" describes who made it when it was made, and nothing in it ends with the
  marriage (where the Act means a later status it says so: "who has since become the individual's spouse", s. 74.1(1)).
  So the pooled gifts, made while the two were spouses, stay the survivor's to claim for their five years, and the
  deceased's own gifts, made while they weren't (`ownGifts`), never were the survivor's: no later return claims those,
  and the raise reaches them. CRA's guidance reads the words the same way the other way round: the final return claims
  "the eligible amount of gifts that the deceased or their spouse or common-law partner made before the date of death",
  and those of the five years before (CRA_DECEASED_DONATIONS_GIFTS, page modified 2026-01-20); neither it, P113 nor
  T4011 speaks of the survivor's later years. A survivor separated from the deceased but still married to them was their
  spouse at every gift: no provision ends a marriage on a separation, where common-law partners aren't through a
  breakdown's separation that lasts at least 90 days, from its first day (s. 248(1) "common-law partner": "a period of
  at least 90 days that includes the particular time"), so a married couple's gifts made apart are pooled (`donations`),
  the survivor's to carry on, and only the gifts made when the two weren't spouses (before the marriage, or after a
  common-law partnership ended) are a person's own. The two returns of the year together stay within what one return
  could deduct (s. 118.93, s. 8 para. 11): a second return's first $200 is at the lowest rate where one return's would
  be at 29%. Without the year before in the request, nothing says what it would take back, so own and pooled gifts (and
  estate gifts blocked by unclaimed own, pooled, or five-years-back expiring gifts ahead of them, since estate gifts are
  taken last) stop at the federal tax (the request is the caller's to complete); left estate gifts past a caller-named
  T3 share still raise when unblocked. The default is the objective `LEAST_TAX` (docs/api.md, Policy names): the least
  tax over the returns that can claim the gifts, so a return claims what its federal tax can use and keeps the rest for
  a later return's federal credit, and past it only where none can claim them (the owner's decision, 2026-12-06, once
  `UP_TO_THE_FEDERAL_TAX` made a second way to choose; the name it replaced, `MOST_THE_FEDERAL_TAX_CAN_USE`, which the
  engine no longer has, named only its first step; `LEAST_TAX_KEEPING_WHAT_CARRIES`, never built, was considered and
  breaks the policy names' grammar). `YEAR_OF_DEATH_FIRST` keeps its name: it is the carry-back's order, which the raise
  follows. In the projection, estates raise a will's gifts past the federal tax once their first T3 takes its share
  (docs/model/estates.md, Conventions, Where a gift by will is claimed; for estates with private-corporation shares, the
  final return raises inside `SharesAtDeathCalculator` per way and the year before raises in `CarryBackBook` after the
  chosen way's T3 claims). `UP_TO_THE_FEDERAL_TAX` stops every claim at the federal tax, for a filing whose gifts left
  aren't lost though the request can't show it: the projection's gifts before the shares at death, where each way's
  filing of the final return claims them (docs/model/estates.md, Conventions, Gifts before the shares).

- **Gifts ordering**: Within the same donation year, a taxpayer's `ownGifts` are consumed before the shared household
  pool. Of a final return's gifts of the year carried back to the year before, the law orders none among themselves
  (which receipts each return claims is the legal representative's): what goes back is the person's `ownGifts` first,
  then the pooled gifts they made (`giftsMadeByThem`); chosen, of the household's gifts of the year the year of death's
  returns leave, those the person made are taken as left first, the survivor's after.

- **The estate's gifts last**: A graduated rate estate's gifts a final return or the year before claims (`estateGifts`,
  s. 118.1(1) "total charitable gifts" (c)(i)(C), within s. 118.1(5.1)'s 60 months, of property the estate took on the
  death) are the person's return's alone and are taken after every other gift its claim can take: its own, and of the
  household's pool what the other's claim leaves (a claim that drew on the estate's past a pool's gift no return deducts
  is read as taking the pool's instead, oldest first); carried back, after the year of death's own and pooled ones.
  Where the estate gives after the year of death (its gift is made when it transfers the property, s. 118.1(5)(b)), this
  is the law: s. 118.1(2.1) considers no gift of a year deducted until the gifts of earlier years that can be are. Where
  it gives in the year of death, the law orders none of the year's gifts, and the engine keeps the same order (a
  convention): one rule however the estate's timing falls, what the deceased's returns leave of the pool stays the
  survivor's to carry forward five years, and what they leave of the estate's is its T3s' to claim (s. 118.1(1)
  (c)(ii)). The alternative, the estate's first, would leave the survivor less and the estate more. What the returns
  leave is `carriedForward.estateGifts`; that s. 118.1(5.1) applies is the caller's to say.

- **Year of death's claims cut by what went back**: Where a given `giftsClaimedInYearBefore` takes gifts of the year of
  death its claims took (the law gives no order between them), the claims are cut by them: first the people whose gifts
  went back (by their own gifts that did, then the pooled ones, each by no more of the pool than its claims took of it),
  then the others, in the request's order, each final return's line 34000 before its separate return's. A claim past
  line 9's limit deducts the limit: the gifts past it are no deduction's, so the year before takes them first, and the
  claim is held at what it deducted. The year of death's claims are read as its returns file them with every field the
  year refuses as the request gives it read as not given (a refused deduction moves no net income, so no limit). A
  separate return's claim left to choose is cut as chosen: the chosen claim is the claim filed (the request with its
  elections written in files the same, docs/architecture.md), so a claim chosen under the gifts left leaves the
  difference on the final return's line 34000. The alternative, the claims as first filed cut and the separate return's
  then chosen within what's left, is a result no written request gives, so it isn't used. Of the year's own gifts, a
  dying person's claim is read as taking the pool first and their own last, a survivor's their own first; of the pool,
  the gifts no dying person made first, then the dying people's pooled gifts, taken as claimed in the request's order
  (the first person's first); a dying person's draw on the pool leaves what the dying after them claim past their own.

- **Foreign tax s. 20(12) at flips and AMT**: Lands on equal incomes at an Ontario s. 20(2) flip rather than a cent
  past; counts the AMT special foreign tax credit as the federal relief when AMT applies.

- **The payments the returns deem, in every least-tax choice**: each least-tax score is the tax less every payment the
  year's returns deem paid on account of it (`PersonalTax.paymentsDeemed`): the Canada workers benefit (line 45300), the
  refundable medical expense supplement (line 45200) and the province's refundable credits (line 47900; Ontario's CARE
  credit, each province's from its own code). It reaches the rights-or-things election (the rights or things elected out
  of the final return's net income move its s. 118.2 formula amount and its adjusted income), the final return's claims
  (the workers benefit and the province's credits; not the supplement, whose D is the final return's formula amount
  whatever the split), the split with a separate return and the pension split's couple tax; the household's claims move
  no net income or line 21400 or 33200, so their ranking is the same with it. A convention, extending the owner's
  decision of 2026-12-08 for the workers benefit (the claims' first ranking key and the split's objective agree) to
  every payment a return deems, for the same reason and because tax alone would trade a supplement or a CARE credit for
  a smaller cut in tax (a choice that cuts tax by less than the supplement or the credit it gives up). The tax is line
  43500, line 41500 in it (s. 117(2.1) makes the advances tax payable; the pension split's couple tax counts it through
  `Schedule6.couple`): where a choice puts the benefit under the advances, a dollar more of benefit is a dollar more on
  line 41500 and on line 45300 and no cash, which a score without line 41500 would count as a dollar saved. The scores
  move only where the advances pass the year's benefit. The pension split's proof doesn't reach them: where the
  supplement may be paid on either return (a line 21500 or 33200 at either end, (c) met, 18, and the family's adjusted
  income short of where B takes the maximum) or a province's refundable credits are positive at either end, every piece
  takes the fallback, its slope bound widened by the supplement's (25% of 3% a return, 5% of what the deductions move
  the family's income) and its floor by the most they pay. A CARE credit steps with family income only as the s. 20(12)
  deductions or the OAS recovery move it, within the fallback's $25 margin.

- **Who pays a medical expense in a plan**: the Act follows the payer (s. 118.2(1) B(d), "paid by the individual"), a
  fact of the request, so the standalone calculator uses each entry's `payerId` as given. In a projection, a couple's
  reassignable medical expenses (for either spouse or a shared dependant) are assigned to whichever spouse minimizes
  combined household tax less refundable medical expense supplement (ss. 118.2, 122.51), splitting attendant care above
  the `$10,000` federal per-payer cap (s. 118.2(2)(b.1)) when that saves tax, and keeping the paying-account assignment
  on a tie (`MedicalExpenseOptimizer`).

- **Child care and medical payers in the projection**: Joint-account payments split 50/50 (largest remainder for odd
  cent); post-death payments belong to the surviving spouse. For medical expenses, this is the paying-account assignment
  used directly for non-reassignable expenses and as the tie-break for couple optimization above.

- **Planner totals**: `grossIncome`, `afterTaxIncome`, and `totalTax` include separate rights-or-things returns; each
  return's own `totalTax` remains its line 43500.

## Rounding

- Standard form-line precision and working figures (`WorkingMoney`): docs/model/conventions.md, A form's precision.
- Every T1, Schedule 2/3/6/7/9/11, T1A, T691, T1206, ON428, ON479, and ON479-A line writes at the cent, half up, and
  subsequent lines read the written figure (including bracket chart columns, Schedule 9's rounded-up claim, Ontario
  surtax tiers, and instalments).
- Foreign tax share (s. 126(1)(b)) is held as an exact `Ratio` and rounded once at the cent; s. 20(12) deduction is the
  least whole cent leaving no foreign tax uncovered. Marginal rates measure tax on the next `$100` (0.01% steps).

## Indexing and years

- Pre-first-stored-year refusal and standard unrounded indexing chains (ITA s. 117.1, Ontario s. 23, 3-decimal CPI
  ratios to nearest dollar): docs/model/conventions.md, Published and projected years.
- `reference/tax/personal/<year>/federal.json` and `on.json` store `unrounded` chains (verified at startup to round to
  the published figures) from their statutory base years. The medical expense threshold is chained from the Act's own
  base, s. 118.2(1)'s `$1,813` of 2004 (s. 117.1(2)(k)), like the rest: `$2,833.8064336266` for 2025 and
  `$2,890.4825622991` for 2026, which round to CRA's `$2,834` and `$2,890`.
- The refundable medical expense supplement's amounts (s. 117.1(2)(n), (o)) chain from their enactments: s. 122.51(2)'s
  $1,000 of 2006 and $21,663 of 2005 (S.C. 2006, c. 4, s. 70), and (1)'s $2,500 of 1997 (S.C. 1998, c. 19, s. 32),
  indexed from 1998 by s. 117.1 as it then read: the 1998 and 1999 rises (1.9% and 1.0%) were under the three points its
  formula took off (below), so 1999's amount is still $2,500. The chain rounds to every figure CRA prints for 2023 to
  2027 and to the 2025 Federal Worksheet's $4,390. `$1,503.8361801801`, `$4,390.4138638074` and `$33,294.3104410096` for
  2025 round to the worksheet's `$1,504`, `$4,390` and `$33,294`.
- The OAS recovery threshold chains from s. 180.2's $50,000 of 1989: S.C. 1990, c. 39, s. 48 enacted Part I.2 for "the
  1989 and subsequent taxation years" and s. 24 put s. 180.2(1)'s amount under s. 117.1 from 1990. Until 2000 s.
  117.1(1)'s formula was "(A/B) – 1.03", the index's rise past 3% only (S.C. 2000, c. 14, s. 37 made it "(A/B) – 1" for
  2000 on; the bill's first-reading note to clause 37 quotes the formula replaced): 1.7% for 1990, 1.8% for 1991, 2.8%
  for 1992 and none from 1993 to 1999, `$53,214.7284` before rounding. S.C. 1996, c. 21, s. 46 replaced Part I.2 for
  1996 on with $50,000 written again; that didn't restart the chain, s. 117.1(1)(a) indexing "the amount to be used
  under those provisions for the preceding taxation year". 1992's 2.8% is the index's as then published: the stored
  series (Statistics Canada's, since rebased to 2002) rounds that year's ratio to 1.059 where the series of the day gave
  1.058. Factors are in thousandths, and only 2.8% gives CRA's `$93,454`, `$95,323` and `$97,801` for 2025 to 2027 (2.9%
  gives $93,545 for 2025); the same factor takes s. 118(1)'s $6,000 of 1988 to the $6,456 S.C. 1998, c. 19, s. 21
  writes. `$93,453.8725304421`, `$95,322.9499810509` and `$97,801.3466805582` are stored for 2025 to 2027.
- Ontario's caregiver credit (s. 9(6.1)) indexes its base (`$21,195` enacted) and floor (`$16,401` enacted) separately;
  the maximum is the difference of the two rounded amounts. Ontario's `$150,000` / `$220,000` brackets and CARE
  thresholds are not indexed.
- Ontario's medical attendant-care caps (Taxation Act, 2007 s. 23(1) para. 3, indexing ITA s. 118.2(2)(b.1)'s `$10,000`
  and `$20,000` in the year of death) chain from 2000 under Ontario's tax-on-income indexing (2001 to 2009 factors
  `2.7%`, `3.5%`, `1.7%`, `2.9%`, `1.9%`, `2.2%`, `2.1%`, `1.5%`, `2.3%`, matching Ontario's published basic personal
  amount from `$7,231` in 2000 to `$8,881` in 2009 — 2006's `2.2%` on the 1992=100 CPI base of the day where the rebased
  2002=100 series gives `2.147%` — followed by 2010 to 2027 from Ontario CPI v41691919). The chain preserves the exact
  2:1 unrounded ratio and rounds to CRA's published `$17,147` / `$34,293` (2024) and `$17,627` / `$35,253` (2025),
  giving `$17,626.6286997315` / `$35,253.2573994631` (2025), `$17,961.5346450264` / `$35,923.0692900529` (2026), and
  `$18,338.7268725720` / `$36,677.4537451440` (2027).

## In the projection

- `HouseholdTax` / `TaxAtYearEnd` builds each year's household request from booked slips, flows, and events, including
  pre-start pays (`taxWithheldBeforeStart`) and pre-start instalments (`taxInstalmentsBeforeStart`) in the start year.
- **Dependant returns**: Plan dependants file single-person returns via `DependantReturns` while alive (through any
  `lifeExpectancy` year) for their own income, (for children) school years (computing tuition credits, transferring
  unused tuition up to `$5,000` to parents via `tuitionTransfersFromChildren`, and setting
  `fullTimeStudentOver13Weeks = true` when full-time `school` periods span more than 3 calendar months in the year), and
  RESP educational assistance payments; dependants without own income or school/EAP income have nil income so their
  caregiver and disability credits transfer in full. `PARENT_OR_GRANDPARENT` dependants map to
  `Dependant.Type.PARENT_OR_GRANDPARENT` with claims scoped to their `descendantIds` (and spouses while coupled) and
  eligible-dependant entitlement granted whenever a descendant lives without a spouse at some time in the year. Adult
  taxpayers' opening federal and Ontario `tuitionCarriedForward` / `provincialTuitionCarriedForward` carry forward until
  used.
- **Infirmity dates**: A taxpayer's or dependant's `infirmFrom` / `infirmTo` applies `isInfirmIn(year)` whenever the
  date range overlaps the calendar year (s. 118(1)(a) C, (d): "at any time in the year"); for s. 63(2) C(i)(B) child
  care, any year in which the spouse is infirm counts 52 weeks (`weeksOtherCouldNotCare`), matching the whole-plan
  `infirm` flag.
- **Loss carry-backs**: `CarryBackBook` calls `PersonalTaxCalculator.optimized` with committed `precedingYears` to
  select T1A carry-backs, settles refunds with the loss year's balance (or December 31 in the final year), and cascades
  reworked carry-forwards.
- **Gifts carried back at a death decided after the run** (docs/model/projection.md, Carry-backs decided after the run):
  a death year whose final returns are filed with gains the run doesn't have (s. 70(5): the plan's last death's real
  estate and shares; with corporations, an earlier death whose shares no one in the plan inherits) carries nothing back
  in the run. After it, the year's gifts go back first, on the returns as filed with every gain but the shares' (only
  those that return leaves unclaimed, s. 118.1(1) "total charitable gifts" (c)(i)(B), "to the extent" the final return
  didn't deduct them), before the shares at death are worked, so each way of the shares sees the year before's claim
  (docs/model/estates.md, Conventions, Gifts before the shares), that claim sized with the year's losses carried back
  first but not booked; then its losses, on the returns as filed with the shares' gains too: a gain absorbs the capital
  loss it meets (s. 111(8)), so no loss is placed that the return as filed doesn't have. The shares at death are then
  worked again on the returns as filed, and the gains they deem must be the ones the decision read, or the projection
  fails (`PlanProjection.sameGains`): a decision once made isn't made again.
- **Deaths**: Every plan death is December 31, so pre-December-31 death rules (such as CWB advance s. 122.72(7) and
  mid-year spouse-death eligible-dependant checks) are outside projection scope (docs/model/README.md, Scope).
- **Child care, medical, and Ontario `eligibleIndividualId`**: Mapped from `CHILD_CARE` and `MEDICAL_EXPENSE` budget
  flows (with `supportingPersons` and clause (B)/(D) weeks) and `ChildBenefitRequests.recipientsIn`.

## Verification

- Verified per docs/model/README.md, How each calculator is verified, against RC4064, RC4065, and T1032 published
  examples (`src/test/resources/published/personal-tax/`) and a unified isolated reference model
  (`personal.tax.specification`: `PersonalTaxComparisonTest`, `PayDeductionsModel`), comparing all figures and refused
  field sets (`R0 ∪ R1`) exactly with no tolerances.
- The gift carry-back's model (`GiftCarryBackModel`, beside `LossCarryBackModel`, sharing its `Household` and the
  preceding years as last assessed): the year before reassessed with the deceased's line 34000 the drawn
  `giftsClaimedInYearBefore` (taken to its limit, all of net income), every other claim in it as assessed, on the year
  as a loss of the same year carried back leaves it (the losses first, then the gifts); its pool the year before's plus
  the person's `ownGifts`, `giftsMadeByThem` and `estateGifts` of the year of death, earlier years' gifts first (s.
  118.1(2.1)); its regular and minimum tax and the additional tax it carries on; then the year of death filed with its
  pool less what went back (`ownGifts` first), its line 34000 held, its carryover claim chosen again. It chooses
  nothing: the claim is drawn and given to both sides. Drawn (`PersonalTaxGenerators.giftCarryBacks`): a death in the
  year, one person's or a couple's, with the year before given four times in five (a single's at times a couple's whose
  other died in it); the year before's claim as last assessed at times below what it could use, with earlier gifts left;
  minimum tax binding at times in the year before, and an s. 127.51 minimum amount in the year of death; the gifts from
  nil to past the final return's income; the claim below, at, between and past its limits, at times with a T1A too, at
  times on a person not dying or with no year before (refused).
- T4002 (2025) has no worked example of a T2125's net income, Part 7's carry-forward or a Schedule 8 computation the
  request can take (its examples are bookkeeping journals, partners' GST rebates, farming and fishing, motor vehicle
  charts, the convention's $50 a day, a private health services plan, a daycare's area and hours, and CCA): no published
  example for self-employment.
- Published-example caveats: CRA publishes no full worked T1 or ON479-A example; T1032 Step 5 tax-withheld splitting,
  T4037 capital gains reserves, and principal-residence examples belong to other calculators or outside request scope.
  Pending 2026 form examples: docs/roadmap.md, Annual upkeep.
- Worked examples, only what the model can't see (docs/testing.md, Scenarios): `PersonalTaxWorkedExamplesTest`,
  Ontario's overlapping brackets under high projected inflation (past the model's 4% draw), the pension-splitting
  search's tie-breaking near last year's split (`splitPensionDeductionLastYear`), and Form T1A carry-back trimming with
  `LOSS_CARRYBACK_PAST_THE_LOSS` warnings when `precedingYears` is omitted. A hand check of a rule inside the model's
  comparison isn't kept beside it. Validator and calculator refusals live in `PersonalTaxValidationRefusalsTest`, while
  the endpoint keeps its 400-shape (`invalid-child-care-who-paid`) and JSON-reader (`invalid-province`,
  `invalid-wrong-type`) scenarios for `ScenarioTest`.
- Wire contracts (`scenarios/personal-tax/wire-contract*`): full responses kept for the response as Jackson writes it,
  one for each list, shape and `_type` the first doesn't give, their figures the model's and the worked examples'.
