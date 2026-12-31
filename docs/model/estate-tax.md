# The estate's tax

## Scope

- Covered: a Canadian-resident trust's T3 return — graduated rate estate (code 903), other testamentary trust (code
  900), inter vivos / family trust (code 300), alter ego trust (code 336), or joint spousal/common-law partner trust
  (code 335) (Ontario's provincial rules so far): income by kind, carrying charges, prior-year losses, charitable gifts,
  beneficiary allocations and T3 slips (Schedule 9), ss. 104(13.1)/(13.2) designations, federal tax (Schedule 11),
  minimum tax and carryover (Schedule 12), Ontario tax (T3ON), capital distributions (s. 107(2)/(2.1)), deemed
  dispositions (s. 104(4), Form T1055), and instalments (s. 156).
- Not covered: `src/main/resources/scope/estate-income-tax.json`, the calculator's own exclusions (other kinds of income
  and deductions, a non-resident beneficiary and the other taxes and credits, the facts of an estate the request doesn't
  ask, the minimum tax's other adjustments, a lifetime trust's elections, a trust created before 1972, which is refused,
  and the T3's lines not written), and docs/model/README.md, Scope.

## Sources

- Income Tax Act ss. 3, 20(11), (12), 38, 40(3.3), (3.4), 75(2), 82(1), 104(4), (6), (13)–(13.4), (19), (21)–(22.3),
  107(2), (2.1), (4), (4.1), 111(1), (1.1), (3), (8), 112(3.2), (3.3), 117(2), 117.1, 118.1(1), (3), 118.92, 120.2(1),
  (3), 121, 122(1), 126(1), (7), 127.5–127.55, 150(1.2)(j), 156, 156.1, 164(6), 248(1) "graduated rate estate", 249(1),
  (4.1); Taxation Act, 2007 (Ontario) ss. 3(1), 6(1), 7.1, 8, 9(21), 15, 16, 19.1, 19.2, 21, 23
  (`src/test/resources/law/`).
- 2025 T3 return, Schedules 1, 9, 11, 11A, and 12, T3ON, and Guide T4013 (`src/test/resources/forms/`); T4013 line 28
  example (`src/test/resources/published/estate-income-tax/`).
- Rates and brackets: personal tax tables (`tax/personal/<year>/federal.json` and `on.json`).

## How it works

### Trust types, rates, and minimum tax

- A graduated rate estate (GRE, code 903) uses individual graduated rates (federal and Ontario, with Ontario surtax on
  T3ON line 27, no personal credits, health premium, or tax reduction) while its tax year ends within 36 months of
  `dateOfDeath` (ss. 248(1), 249(4.1)), and pays no minimum tax (s. 127.55(f)(i): a trust referred to in s. 150(1.2)(j),
  a graduated rate estate; T3 Schedule 12 lists it among the trusts not subject), though it still works its minimum
  amount and carries its additional taxes over (Readings, GRE and death-year AMT carryover). After 36 months, and for
  any other trust (codes 900, 300, 335, 336), all taxable income is taxed at the top rate — 33% federal (s. 122(1)(a))
  and 20.53% Ontario (TA 2007 s. 7.1(1)(a), no surtax, s. 16(5)), with gifts above $200 credited at 33% / 17.41% — and
  minimum tax applies where greater (s. 127.5, Schedule 12).
- Minimum tax (Schedule 12): recomputes adjusted taxable income under s. 127.52(1) — net income (positive or negative,
  before s. 3(f)) with regular capital gains at 100% and capital gains on gifts of publicly listed securities
  (`giftedSecuritiesCapitalGains`, Schedule 12 line 6) at 30% under s. 127.52(1)(d.1) (netted against current-year
  regular capital losses under s. 3(b) not below nil) less s. 104(21) designations, 50% of carrying charges (s.
  20(1)(c)/(bb)), no dividend gross-up, floored at nil, less net capital losses claimed and 50% of non-capital losses
  claimed — taxed at 20.5% with no exemption (s. 127.51 C(b)), less 80% of the gift credit (s. 127.531(c)) and the
  special foreign tax credit (s. 127.54(2)). Excess over regular tax carries over for 7 years (s. 120.2(3)); Ontario
  adds `5.05 / 20.5` of the excess plus 56% surtax (TA 2007 s. 19.2(3.1), (6)) and measures its foreign tax credit on
  what the special credit leaves (s. 21(3)).
- Minimum tax carryover (s. 120.2(1), Schedule 12 Part 7, Schedule 11 line 20): applies for all trusts against federal
  tax before foreign tax credit down to the minimum amount (even for a GRE, which still computes a minimum amount).
  Balances in `minimumTaxCarriedForward` are tracked by origination taxation year, each named by its last day, across
  the 7 immediately preceding taxation years (s. 120.2(1)(a)), counted in the trust's own taxation years (Readings, The
  trust's taxation years): buckets older than 7 taxation years drop on entry into `carryoverExpired`, remaining
  unexpired buckets apply oldest first (FIFO), any balance remaining from the seventh taxation year before expires
  unused at year end into `carryoverExpired`, and remaining unexpired buckets together with the current year's
  `additionalTaxes`, under the year's own last day, pass to `carryoverByYear` (summed in `carryoverForNextYear`). A
  scalar `minimumTaxCarryover` without `minimumTaxCarriedForward` is treated as originating in the taxation year
  immediately preceding, so it is refused in the trust's first. Ontario's credit (TA 2007 s. 15, T3ON line 23) is the
  lesser of Ontario tax after gift and dividend credits and `5.05 / 20.5` of the federal deduction, applied before
  surtax and foreign tax credit room, and nil in an AMT year.
- Dual wills with the same estate trustees form one estate for tax (CRA's view).

### Alter ego, joint partner, and 21-year deemed dispositions

- Alter ego (code 336) and joint partner (code 335) trusts are inter vivos trusts (created after 1999 by a settlor aged
  65+; validated). Their deemed disposition occurs at the end of `lifetimeBeneficiaryDateOfDeath` (s. 104(4)(a)), which
  also ends the taxation year (s. 104(13.4)(a)): `deemedDispositionGains` (Form T1055) join taxable capital gains, s.
  127.55(e) lifts minimum tax, income stays in the trust (s. 104(13.4)(b.1) reaches only pre-2017 testamentary spousal
  trusts), and s. 104(6)(b) deducts payouts only past B(i)(B) (the deemed gains) while beneficiary slips remain
  unchanged.
- The s. 104(4) day (`TrustDispositionDays`): `lifetimeBeneficiaryDateOfDeath` for an alter ego/joint trust in the year
  ending on it; otherwise 21 years after the latest of `trustCreated` and that death (s. 104(4)(b)), and every 21 years
  thereafter ((c); Feb 29 falls to Feb 28 and stays there). On that day, remaining `holdings` are deemed disposed of and
  reacquired at FMV; s. 75(2) contributor shares are attributed to contributors (summed per contributor and written once
  at the cent), and the remainder joins trust capital gains (Form T1055). Distributions on or before the day precede the
  deemed disposition; `holdings` returns year-end cost amounts.

### Income, allocations, designations, credits, and losses

- The response's T3 writes lines 1 (taxable capital gains), 3 (actual amount of dividends), 4 (foreign investment
  income), 5 (other investment income, `otherInvestmentIncome`), 12 (other income, `otherIncome`), and 13 (total
  income). A property in `deemedDisposition` is written with its `proceeds`, `adjustedCostBase` (Schedule 1 column 3),
  `gain`, and `stopLoss`.
- Total income includes dividends at actual amounts; gross-up on kept dividends joins at line 31. Carrying charges (line
  15, s. 20(1)(c)) come off before allocations; excess past kept income plus gross-up (excluding s. 75(2) income) is a
  non-capital loss (s. 111(8)). A GRE's net capital loss in its first three taxation years (for deaths after August 11,
  2024; first year before) is reported for s. 164(6) carry-back.
- Beneficiary allocations (line 29, Schedule 9, T3 slips): payouts cannot exceed trust income before s. 104(6) (any
  excess is a non-deductible capital distribution). Designations preserve character on T3 slips: capital gains (s.
  104(21), box 21, less the s. 104(13.2) amount (Readings); the taxable part past it is box 26 other income),
  eligible/non-eligible dividends (s. 104(19), boxes 49–51 and 23/32/39, floored to the cent with fractional remainders
  in box 26 and grossed up in the trust), foreign income and proportionate foreign tax (s. 104(22), boxes 25 and 34),
  and other income (box 26). Allocations may alternatively specify slip boxes directly: a slip's box 26 past what its
  payout can be of the trust's income (the taxable part of its gains past box 21, its other income, and what boxes 49,
  23 and 25 leave of their kinds) is refused on `allocations[i].slip.otherIncome`; slips reporting more than the trust's
  income are each taken at the one share of every kind that pays the income out, with the warning
  `T3_SLIPS_PAST_THE_INCOME`; box 21 given past the trust's net taxable capital gains is taken to them and the taxable
  part past them put in box 26, with the warning `T3_GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS`. Allocations past available
  non-gain income kinds are refused.
- The slip's type of beneficiary (box 18, `beneficiaryCode`: an individual, a corporation or a trust, left out an
  individual): T4013 fills the dividends' taxable amounts and credits (boxes 32, 39, 50, 51) only "if the beneficiary is
  an individual or a trust", so a corporation's slip leaves them nil; the trust's lines don't move.
- Dividends paid but not designated (`dividendsDesignated` false): s. 104(19) designates to a beneficiary "in the
  taxpayer's taxation year in which the particular taxation year ends", and (a)(ii) asks for an amount included in its
  income; a beneficiary with no such year (a corporation that ceases to exist before the trust's year ends) can be
  designated none. The trust deducts the payout all the same (s. 104(6)(b) A), the slip carries it in box 26
  (`dividendsNotDesignated`), and the dividends stay the trust's for s. 82(1)(b)'s gross-up and s. 121's credit, as a
  fraction of a cent past the designation does. Refused with a given slip (its boxes designate) and on s. 75(2)'s
  allocation (designated to no one). A flag on the allocation, its dividends still given by type, the owner's decision:
  whether s. 104(19) can designate is a fact of the beneficiary (a taxation year in which the trust's ends), the same
  for every dividend paid it, so none of an allocation's is designated where any isn't. The alternative, amounts not
  designated by type beside the designated ones, would let a request split what the law doesn't.
- Designations under ss. 104(13.1) and (13.2) (line 28): keep distributed income taxed in the trust so prior-year losses
  absorb it, void if taxable income exceeds nil (s. 104(13.3); warning `T3_DESIGNATION_INVALID`). Slips shrink
  proportionately (T4013 proportionate share formulas).
- The response's `schedule1` (Schedule 1 lines 1100 and 21) and `step5` (T3 lines 50, 51 and 78) are the return as it
  was asked: line 21 is the request's `capitalGains` (`informationSlipsCapitalGains` the part of it from the trust's own
  slips, which moves no tax), without the s. 104(4) day's gains (Form T1055, `deemedDisposition`) and the gains the
  return works itself on property distributed or wound up (`distributions`, `windingUps`), each reported with its
  disposition; line 78 is line 50 less `instalmentsPaid`, the only credit of lines 51 to 77 the request asks.
- Charitable gifts (Schedule 11A, line 17): capped at 75% of net income (excess refused past total gifts, capped to 75%
  limit); unused gifts carry forward 5 years. A gift by will is the estate's (s. 118.1(5)); `donations` are the T3's
  gifts of the year and the five before ((c)(ii)(A)) and a graduated rate estate's s. 118.1(5.1) gifts of a later year
  of the estate's while it was one ((c)(ii)(B)). Of them, what the deceased's final return and the year before deducted
  ((c)(i)(C), the personal tax calculator's `estateGifts`), `donationsClaimedByTheDeceased`, is no T3's to claim: a gift
  counts "to the extent it is not otherwise included" in any individual's deduction, so the T3's pool, the 75% limit's
  gifts and what carries forward are `donations` less it, and a claim past what's left is refused, as is a deceased's
  claim past `donations` or any positive `donationsClaimedByTheDeceased` on a trust other than a graduated rate estate
  (s. 118.1(5.1)). How the gift is split between the returns is the legal representative's and the trustees' (s.
  118.1(3)); that s. 118.1(5.1) applies is the caller's to say. Capital gains on gifts of publicly listed securities
  (`giftedSecuritiesCapitalGains`) have a nil regular taxable capital gain (s. 38(a.1)), adding nothing to total income,
  s. 104(21) designation room, s. 111(1.1)(a) loss room, or s. 118.1(1)'s 25% `B` limit addition (capital losses on
  gifted securities remain regular s. 38(b) losses in `capitalGains`).
- Foreign tax: credited up to 15% of foreign income (federal first, Schedule 11 line 25; Ontario on remainder, T3ON line
  33; tax otherwise payable after gift credit and before dividend credit); excess over 15% deducted under s. 20(11).
  Unused creditable tax within 15% may be deducted under s. 20(12) (`CREDIT_FIRST` default).
- Prior-year losses: net capital losses (line 35, capped at s. 3(b) taxable capital gains, oldest year first at each
  loss year's inclusion rate) precede non-capital losses (line 34). Claims past available losses are refused. A net
  capital loss balance is named by its loss year's last day, in the request and in the response's `netCapitalLosses`
  (the year's own loss under the year's own last day), its inclusion rate the one in force for the calendar year it ends
  in; a loss year is one of the trust's own taxation years, before the year or one of the three immediately following
  (s. 111(1)(b)), and anything else is refused (Readings, The trust's taxation years). The non-capital losses are named
  the same way, in the request and in the response's `nonCapitalLosses` (the year's own under the year's own last day):
  line 34 deducts those of the 20 taxation years immediately preceding and the 3 immediately following (s. 111(1)(a)),
  the oldest first (s. 111(3)(b)(i)), the twenty counted along the trust's own taxation years; one older, or of a
  taxation year ending before 2006 (S.C. 2006, c. 4, s. 57(4): its ten years have run), has expired, as has what a claim
  leaves of one twenty taxation years old at the year's end. What expired is in no balance and no claim may reach it;
  the return warns of it (`T3_NON_CAPITAL_LOSSES_EXPIRED`, its amount what expired), and a plan's trust carries the
  warning.

### Capital distributions (s. 107)

- Distributions in satisfaction of capital interests (`distributions`, optionally a `share` of a holding on `date`) roll
  out at cost amount with no gain under s. 107(2) (beneficiary's capital interest cost is nil under s. 107(1.1)).
- s. 107(4.1) (s. 75(2) having applied to any property of the trust, `subsection75Applied`: each distributed property
  but the parts received from the beneficiary or their spouse, or from a person no longer in existence, `receivedFrom`)
  and s. 107(4) (alter ego/joint trust distribution to a non-lifetime beneficiary on or before the s. 104(4)(a) death)
  force FMV disposition under s. 107(2.1).
- A loss on an FMV distribution to an affiliated beneficiary (`affiliated`, default true under s. 251.1(1)(g)) still
  owned at 30 days is suspended under s. 40(3.3)/(3.4) (`gain` nil, recorded as `suspendedLoss`, beneficiary keeps FMV
  cost, nothing attributed under s. 75(2)). The T3 calculator flags `suspendedLoss` itself because a single-year T3
  request has no multi-year trade history; in the projection, rollout suspended losses are carried into the capital
  property calculator for release tracking (docs/model/capital-property.md). On gains, s. 75(2) shares go to
  `attributedGains` and the remainder to trust capital gains.
- A holding's `windingUp`: what the trust still holds of it is cancelled on the day given (s. 84(2)), its proceeds the
  paid-up capital returned (s. 54 "proceeds of disposition" (j)), listed in `windingUps` with its gain and s. 75(2)'s
  parts as a distribution's; never suspended (no one owns the cancelled shares at the end of the 30 days, s.
  40(3.3)(c)). One on or before the s. 104(4) day comes before that day's end; after it, its cost is the day's value.
- Stop-loss (s. 112(3.2), (3.3), `capital.TrustShareLoss`): a loss on a holding's shares at fair market value (a
  distribution under s. 107(2.1), the s. 104(4) day, a winding-up) is first reduced by the dividends on them, before s.
  40(3.4) suspends what's left (it takes "a loss" as s. 112(3.2) deems it); `stopLoss` gives the reduction, worked
  exactly and written at the cent, half up (the half in (a)(iii) the capital property rules file's
  `capitalDividendStopLossShare`, which the result's tables then list; the same rule the shares-at-death calculator's
  estate takes). Each part of `dividendsOnTheShares` takes its share of the loss by its shares (at the cent by the
  largest remainder, so the parts add up to the loss: docs/model/conventions.md, Splitting an amount at the cent) and
  the receipts on its shares disposed of dated on or before the disposition's day, a distribution's dated before it (the
  day's order below): (a) the capital dividends kept past the loss less the taxable dividends kept or designated to
  individuals, and (b) the dividends designated to a corporation, partnership or trust; the total never past the loss.
  Each part's reduction is a working figure (no line shows it): the parts' total is the reduction written at the cent,
  once (docs/model/conventions.md, A form's precision), so two parts each half a cent from the cent don't make a cent.
  Shares held at the year's s. 104(4) day and disposed of after it take (3.3): only the receipts after the day, (a) past
  half the lesser of the loss and the day's whole gain on them (the holding's, shared by shares, nil where it was a
  loss; s. 75(2)'s part included, since s. 75(2) moves only the taxable capital gain), no life insurance capital
  dividends in (b). Before the day, a part with `deemedDispositionGainPerShare` (an earlier year's day) takes (3.3) with
  it, else (3.2). A graduated rate estate's part with `capitalGainAtDeathPerShare` (shares acquired as a consequence of
  the death) takes (3.2)(a)(iii) in the estate's first three taxation years, its first for a death before August 12,
  2024 (S.C. 2026, c. 3, s. 40(4); `tax/capital/federal.json`'s `estatesFirstThreeYearsFrom`): (a) past half the lesser
  of the loss and the individual's capital gain on them immediately before the death. The estate's years end on the day
  this one does, its month and day (s. 249(5): no more than twelve months, the day unchanged without the Minister's
  concurrence), the first on that day's first occurrence on or after the death (`EstateTaxationYears`: with no year end,
  twelve months from the death each; as shares at death counts them), and the short year its 36 months end (s. 249(4.1))
  is past the third. A death on June 15, 2025: with a December 31 year end, 2025, 2026 and 2027, January 1 to June 15,
  2028 the fourth; with May 31, the years to May 31, 2026, 2027 and 2028; a death on June 15, 2024: its first year
  alone. An estate whose year end the Minister let it change is taken as ending on this year's day throughout.
  Validation refuses the field for another trust, a year ending past the 36 months, or with
  `deemedDispositionGainPerShare`. The projection's estate takes (iii) through the shares-at-death calculator
  (docs/model/shares-at-death.md). Each receipt gives its facts, and the calculator applies (3.31), (3.32) and
  (a)(ii)(C) through the capital property calculator's own rule (`TrustShareLoss.Dividend`): a qualified dividend (s.
  112(6.1): any but a s. 84(3) one; a s. 84(3) one kept, or designated as (b)(iii) says) is left out of (a)(i) and
  (3.2)(b)(ii) where 5% or less was owned and the shares were owned throughout the 365 days before the disposition
  (`ownedSince`), and out of (b)(i) on the same tests or where an individual received it; a designated qualified taxable
  dividend on shares so owned at less than 5% counts with those kept in (a)(ii). Less than 5% established
  (`lessThanFivePercentOfEachClassOwned`) is 5% or less established for (3.32)(a) too: (C)(II) and (3.32)(a) name the
  same persons (the trust, the beneficiary and those not at arm's length with it), so such a dividend counts in (a)(ii)
  and is left out of (b)(i). The 365 days end immediately before the disposition: one at a time in its day (a
  distribution, a winding-up) takes shares acquired on or before the day 365 days before it as owned throughout them;
  the s. 104(4) day's disposition, at the end of that day, those acquired on or before the day 364 days before it
  (`ShareLoss.ownedThroughoutToTheEndOf`), a share being owned from the start of its acquisition day (a convention: the
  law reads instants, the request has days). After the year's own s. 104(4) day the shares were reacquired the day after
  it, so none is owned throughout the 365 days.

### Instalments

- Because a trust is an individual (s. 104(2)), s. 156(1) quarterly instalments apply using the same `TaxPayments` rules
  as T1 (docs/model/personal-tax.md), except for GREs (exempt under s. 156.1(2)(c)). Short years (post-36-month or
  post-death) include only instalment dates falling within the taxation year (each still 1/4).
- Each tax on its own base, the day's amount their total, as an individual's
  (`GraduatedRateEstateTax.instalmentBases()`; the request's `instalmentBasesLastYear` and `instalmentBasesYearBefore`):
  Part I's, T3 line 47 (Reg. 5300: Part I tax less what s. 120(2) deems paid, nil outside Quebec), and the province's
  under its own Act, which reaches a trust as an individual (Ontario's Taxation Act, 2007 s. 1(1) "individual"; s.
  115(3): the tax, T3ON line 13460, less what s. 84 deems paid, none of whose credits a trust's request gives); Part
  X.5's, given (s. 204.94(4): s. 204.94(2)'s B taxes any person whose income includes an accumulated income payment, a
  trust too, the subscriber's (a) read without the estate's paragraph (c)); never Part I.2's, s. 180.2 taxing an OAS
  pension a trust never receives: one given above nil is refused on its field (`EstateIncomeTaxValidationTest`, the
  plan's trusts' `opening` too). s. 156(1)(b)(ii)'s "amount, if any, by which" is each tax's, so one tax's fall never
  offsets the other's rise: the year before Part I $9,000 and Ontario $6,000, last year $12,000 and $1,000, September's
  and December's no-calculation amount is $3,750.00, where one summed base would give $2,750.00
  (`estate-income-tax/inter-vivos-trust-instalments-each-base`). Nothing is withheld from a trust the request describes,
  so each year's net tax owing (s. 156.1(1), A + B, never below nil) is its bases' total, read by the $3,000 test (s.
  156.1(2)(b)) and by CRA's reminders (s. 161(4.01)(d)), which CRA works from net tax owing as an individual's. Part
  I.2's and Part X.5's bases are none in a T3's own year; a past year's given is worked as given.

## Readings

- Line 34's claim past income: s. 111(1)(a) deducts "such portion as the taxpayer may claim" of the non-capital losses,
  so a claim given past what net income less line 35 leaves takes taxable income to nil and is used up whole, the
  balance carried forward the losses less the claim (the request's `nonCapitalLossDeduction`). s. 2(2)'s taxable income
  is income "minus the deductions permitted by Division C" with no floor of its own; the floor is s. 248(1) "taxable
  income"'s ("in no case may a taxpayer's taxable income be less than nil"), on the result, so the whole claim is an
  amount "deducted under this section ... in computing taxable income" (s. 111(3)(a)(i)), and s. 111(8)'s E adds back
  amounts deducted under (1)(a.1) or (b), not (1)(a): the excess is spent (an independent reading, 2026-12-14). Not
  taken: only the part that brings taxable income to nil counted as deducted, which needs the floor inside s. 2(2) or
  s. 111.
- **A distribution at fair market value leaves the beneficiary no gain or loss on their capital interest** (s.
  107(2.1)(c), (1)(a), (1.1)(b); s. 108(1) "cost amount" (a), "eligible offset"): the part of the interest it satisfies
  is disposed of for each property's value less the trust's gain on it (value less its cost amount to the trust, "if
  any") and any eligible offset (a debt the beneficiary assumes: none in a request), so at most the property's cost
  amount to the trust. A capital gain is worked with the interest's cost deemed at least its cost amount, which on a
  distribution is the cost amount to the trust of what's distributed (s. 107(1)(a), "for the purpose of computing the
  taxpayer's capital gain"; s. 108(1) "cost amount" (a)): no gain. A loss is worked with its cost otherwise, nil (s.
  107(1.1)(b)): no loss. So nothing is reported for the beneficiary, the calculator's response and the plan's returns
  alike.
- Credit order (s. 118.92): federal gift credit (s. 118.1) precedes dividend tax credit (s. 121), departing from
  Schedule 11's line order (line 16 before line 17). Total tax is identical, but gift credit can be larger and s. 126(7)
  foreign tax credit room smaller, shifting foreign tax credit to Ontario.
- Gift credit under minimum tax (s. 127.531(c)): allows 4/5 of "the amount that was claimed under section 118.1 ... to
  the extent that the amount claimed does not exceed the maximum amount deductible under that section" — the uncapped s.
  118.1(3) formula credit, as T691 does on T1 — rather than Schedule 12 line 55's reference to Schedule 11 line 17
  (which is capped at regular tax on taxable income). Where AMT adjusted taxable income exceeds regular taxable income,
  gifts whose formula credit exceeds regular tax continue to reduce federal minimum tax and Ontario's s. 19.2 additional
  tax, and `LEAST_TAX` searches past regular tax to capture that reduction.
- Net capital loss creating a non-capital loss (s. 111(8)): `E − F` simplifies to
  `max(0, line35Deducted − (trustIncomeBeforeAllocations − s. 75(2) amounts + gross-up))`, so carrying charges past
  property income beside taxable gains absorbed by line 35 create a non-capital loss, while s. 104(6)(b) allocations do
  not.
- "Deductible under section 126": ss. 127.54(2)(a), 120.2(3)(c)(ii), and TA 2007 s. 21(2) D read the amount deductible
  under s. 126(1), the lesser of the non-business-income tax and (b) on s. 126(7)'s tax otherwise payable (after the
  gift credit and the carryover, before the dividend tax credit), with no other cap, claimed or deducted or not; the
  amount deducted (Schedule 11 line 11180) is the claim up to it and no more than the tax left for it to come off, after
  the dividend tax credit (the individual's reading, docs/model/personal-tax.md, Readings). Under AMT, TA 2007 s. 21(3)
  substitutes the special foreign tax credit, creating a statutory discontinuity at the AMT threshold when the special
  credit exceeds the regular limit. While AMT applies, more non-foreign income can also lower total tax (and jump where
  net income less line 35 crosses nil): federal s. 127.54(2)(a) reads the deductible s. 126(1) amount, whose uncapped
  share times 33% tax otherwise payable can outrun s. 127.51's 20.5% rate (continuously with a s. 111(1)(a) non-capital
  loss, or in a step jump as the denominator crosses nil), lowering both federal minimum tax and Ontario's s. 19.2
  additional tax; and Ontario's s. 21(2) B (which omits s. 19.2 under s. 21(4) para. 2) can rise faster than regular
  Ontario tax and offset s. 19.2 additional tax.
- GRE and death-year AMT carryover: s. 127.55(e)/(f) lifts s. 127.5 alone, not s. 127.51 or s. 120.2(3), so a GRE (or
  death-year alter ego/joint trust) computes a minimum amount with no exemption and generates s. 120.2(3) additional-tax
  carryovers despite paying no AMT (implemented as written; CRA's T4013/Schedule 12 guidance suggests CRA may dispute
  claiming it later).
- The trust's taxation years (`common.TrustTaxationYears`; read at the stored Act, 2026-12-14). s. 120.2(1)(a) carries
  the additional taxes "for the 7 taxation years immediately preceding the particular year", s. 111(1)(b) the net
  capital losses "for taxation years preceding and the three taxation years immediately following the year", and s.
  111(1)(a) the non-capital losses "for the 20 taxation years immediately preceding and the 3 taxation years immediately
  following the year": all count taxation years, not calendar years. A graduated rate estate's taxation year is "the
  period for which the accounts of the estate are made up" (s. 249(1)(b)), at most twelve months and ending on the same
  day unless the Minister concurs (s. 249(5)); the year that would hold the first time it "is not a graduated rate
  estate" is "deemed to end immediately before" that time and "a new taxation year ... is deemed to begin" then, the
  estate "deemed not to have established a fiscal period" (s. 249(4.1)(a)(i), (b)), so that new year is a calendar
  year's rest (s. 249(1)(c)) and two of its taxation years end in that calendar year. A lifetime beneficiary's death
  does the same to an alter ego or joint trust: the year "is deemed to end at the end of that day, a new taxation year
  ... is deemed to begin immediately after that day" (s. 104(13.4)(a)). A testamentary trust that is no estate had
  fiscal periods too until its year was "deemed to end immediately before" the time "immediately after 2015" (s.
  249(4.1)(a)(ii)), and an estate whose 36 months ended before 2016 until then as well ((a)(i): "the first time after
  2015 at which the estate is not a graduated rate estate"); the day is the estate rules'
  `testamentaryTrustFiscalPeriodsUntil`. An inter vivos trust's years are calendar years (s. 249(1)(c)). The return of a
  year a lifetime beneficiary outlived names no death, so the years after it are counted as calendar years: a loss
  carried back across a later death is counted without the year the death ended. A trust has no taxation year before the
  day it was created where the request gives it (`trustCreated`): a lump carryover is refused in that first year and a
  loss year or carryover year before it is refused. So a loss year and a carryover's year are named by their last day
  (the owner, 2026-12-13: the request's JSON a date, `"2025-12-31"`, as a corporation's loss years are, T2 Schedule 4; a
  calendar year can't tell two taxation years ending in it apart, and a `TaxYear` would ask for a first day no form
  gives), the first of two years ending in one calendar year is a preceding taxation year of the second (its loss
  claimed there, its additional tax carried there), and the seven years are counted along the trust's own: from a day up
  to the estate's last as a graduated rate estate, a year every twelve months to that last day, then each December 31.
  What the request can't say is left open, not guessed: the return of a year at or after the estate's last day as a
  graduated rate estate doesn't give the day its accounts were made up to, so any day from the death to that last day is
  taken as an earlier year's last, and the years after it are counted every twelve months from it, but the accounts are
  made up to one day of the year (s. 249(5): no change "without the concurrence of the Minister", which the request
  can't give), so the loss years and carryover years the request names before that last day say it between them: one day
  of the year sets it and the rest are held to it, and where they fall on more than one the provision doesn't say which
  is wrong, so every one of `netCapitalLosses`, `nonCapitalLosses` and `minimumTaxCarriedForward` naming such a year is
  refused (`EstateFiscalPeriodsOnOneDay`); the return of a year before that last day holds each earlier and later year
  to its own day of the year. One day of the year is the same month and day, a month's last day another year's month's
  last (February 28 and the 29th of a leap year); and February 28 every year, a leap year's too, is one day as well (s.
  249(5) caps the period at twelve months and fixes when it ends, it doesn't ask for a month's end: a first period to
  February 28, 2024 and a second from February 29, 2024 to February 28, 2025 are lawful). A leap year's February 28 and
  a February 29 are two days, so no estate has both, and one year has one February day. A lump `minimumTaxCarryover` is
  of the year immediately preceding, under which the response's `carryoverByYear` carries what is left of it: in the
  year s. 249(4.1) cut short on the estate's last day as a graduated rate estate, that is the last time the accounts'
  day came before it, where a loss year or a carryover year names that day, and where none does the key is a
  convention's, the day twelve months before the year's end: the earliest day the preceding year can have ended on (s.
  249(5): a period of at most twelve months), which stands for it without being a day its accounts were made up to. The
  next return takes that key as given, beside loss years that name the accounts' day (the short year's return naming
  none, then the next naming December 31, 2024, is no change of the accounts' day): in the return of a year at or after
  the estate's last day as a graduated rate estate, a year named by the day twelve months before that last day is the
  year immediately preceding the one that ended on it, whatever day the accounts are made up to; it doesn't set that day
  and isn't held to it, and it is counted as that year is, the short year the first after it either way. No fact is
  added for it: the request has no field for the day the accounts are made up to, the keys saying it. A return of a year
  ended February 28 that follows a leap year, naming no year in that February, takes the year before to have ended on
  the month's last day, the 29th; accounts made up to the 28th are said by a loss year or carryover year naming it, or
  by correcting the key carried.
- 2/3 inclusion rate stress case under AMT: s. 127.52(1)(d)(i) includes 100% of gains while (g) adds the s. 104(21)
  designation (at 2/3) on top of s. 104(6) (at 2/3), deducting 4/3 of designated gains (implemented as written).
- Payouts of gains exceeding income under AMT: each extra cent of income allows another cent of designated gain
  deduction under s. 104(6)(b) and again under s. 127.52(1)(g)(ii)(A), reducing AMT by 20.5% per cent until payouts fit
  within income (implemented as written).
- Carryover and foreign tax credit order: s. 126(7) is after s. 120.2(1), while s. 120.2(1)(b)(i) is before s. 126;
  Ontario's s. 15 credit precedes surtax (s. 16(2)) and foreign tax credit room (s. 21(4)). In that room (s. 21(4) para.
  2, the Division read without s. 19.1) the s. 15 credit is worked again with no dividend tax credit taken off its s.
  15(1)(a) room, and the surtax on what it leaves; T3ON's foreign tax credit reads the credit as deducted, after the
  dividend tax credit, so the return departs from the form where that credit cut the carryover.
- Foreign tax credit's share (s. 126(1)(b); TA 2007 s. 21(2) B): the tax otherwise payable times the foreign income over
  the income less the net capital losses deducted, uncapped, so more than that tax where the income is below the foreign
  income, federally and in Ontario alike (the individual's reading, docs/model/personal-tax.md, Readings), not T2209
  note (2)'s cap. Ontario works its own ratio from its Act: F is G, the trust's income earned in Ontario (its income for
  the year under ITR s. 2601(1): resident in the province on the last day of the year, with no income for the year from
  a business with a permanent establishment outside it) with no split income (ITA s. 120.4(1) "specified individual"
  excludes a trust), less H, the federal (III)'s net capital losses, so it equals the federal ratio. Ontario's B takes
  the ratio itself: s. 21(2) defines the credit apart from the tax s. 21(1) deducts it in computing, so the credit
  written can be more than the tax it takes to nil (T3ON line 13430).
- Foreign tax designation (s. 104(22.1), (22.3)): each beneficiary's box 34 (`A × B / C`) and the trust's kept tax are
  written independently at the cent, half up, and need not sum to total foreign tax paid.
- s. 104(13.2) and s. 104(21) interaction: the amount designated under s. 104(21) is the one before s. 104(13.2), whose
  (a) deems its amount not payable "except in the application of subsection (13) for the purposes of subsection (21)";
  s. 104(13.1)'s deeming has no such exception, so what it takes off a beneficiary's gains stays off. s. 104(21)(d)
  holds the total to the net taxable capital gains (s. 104(21.3), D the whole of line 35, the part that absorbs the
  gains s. 104(13.2) keeps among it), each beneficiary's in proportion. s. 104(13.2)(b) then reduces "the taxable
  capital gains of the beneficiary otherwise included ... by reason of subsection 104(21)" by the beneficiary's s.
  104(13.2) amount, not below nil: box 21 is that, grossed up, and the rest of the beneficiary's s. 104(13) amount is
  income from the trust without a gain's character, in box 26. s. 104(21.2)'s A (G − H) and B (the s. 104(21) amount
  past the s. 104(13.2) one) read it the same way; s. 127.52(1)(g)(ii)(A) adds "an amount designated by the trust under
  subsection 104(21)", the amount before s. 104(13.2). Each beneficiary's s. 104(13.2) amount is A/B × C of these
  designations ("A is the amount designated by the trust for the year in respect of the beneficiary under subsection
  104(21)"), not of the gains paid: where s. 104(13.1)'s parts differ, so do the shares (Alex and Sam each paid $1,000
  of gains, Alex $1,000 of other income besides, $400 under s. 104(13.1) and $60 under s. 104(13.2): s. 104(13.1) takes
  $266.67 and $133.33 off their $500 of taxable gains, the s. 104(21) designations are $233.33 and $366.67, and the $60
  splits $23.33 and $36.67, not $30 each; scenario `inter-vivos-trust-gains-designated-two-beneficiaries`). So where
  line 28 keeps every gain paid out the s. 104(21) designation is still the s. 104(13.2) part, up to the net taxable
  capital gains, and the minimum tax deducts it though no beneficiary has a gain (scenario `designations`). Odd as
  written: the amount kept comes off the beneficiary twice, once through D and once through (b) (the trust's own $1,000
  gain, $500 taxable, all paid to Sam, $100 of losses claimed and $100 designated under s. 104(13.2): net taxable
  capital gains $400, Sam's taxable capital gain $300, the other $100 of Sam's $400 in box 26; scenario
  `inter-vivos-trust-gains-designated-beside-losses`); and where the losses could take every gain the designation stops
  a cent short and leaves the beneficiary no gain at all (with $500 of losses, $499.99 designated, a s. 104(21)
  designation of $0.01 less $499.99: box 21 nil; `inter-vivos-trust-gains-designated-losses-take-every-gain`). The
  alternative not taken is the T3 guide's (T4013, line 921): it reduces the amount available for designation only by s.
  104(13.2) amounts "other than amounts for which a deduction has been claimed on line 35", so it would give Sam the
  whole $400 as a taxable capital gain (box 21 $800, box 26 nil); the engine follows the Act.
- s. 104(13.2)'s designation needs a s. 104(21) designation to share (its A/B, B above nil), so gains of the trust's own
  paid to a beneficiary other than a s. 75(2) contributor (any amount, a half cent taxable too) and room under s.
  104(21)(d): net taxable capital gains (s. 104(21.3)) above nil, D the whole of what s. 111(1)(b) deducts on line 35,
  the losses that absorb the gains the designation keeps among them ("the amount, if any, deducted under paragraph
  111(1)(b) in computing the trust's taxable income"; nothing sets that part aside). Past that it is refused on
  `amountsDesignated.taxableCapitalGains`; with line 35 left out, line 35 is the one the designation leaves. Odd as
  written: a designation keeping every gain the trust's losses then absorb leaves no net taxable capital gains, so it
  fails where one a cent less stands; `MOST_THE_LOSSES_CAN_USE` designates the most that leaves them above nil. The T3
  guide's line 28 example (B $3,000 against $2,000 of net taxable capital gains after its $1,000 loss) gives the same
  designations either way. Otherwise s. 104(13.2)'s C is bounded only by (i) less (ii), what s. 104(6) would deduct of
  the others' income.
- s. 104(6)(b) B(i)(A) and (B) on alter ego/joint trusts: until the year of the s. 104(4)(a) death, income payable to a
  beneficiary other than the individual whose death triggers s. 104(4)(a) (e.g., the first-to-die spouse in a joint
  trust) is excluded from s. 104(6) deduction while still included on their slip (double-taxed as written). In the death
  year, B(i)(B) excludes s. 104(4) deemed taxable gains from the deduction whether paid out or kept, so payouts to the
  settlor up to the deemed gains are double-taxed (narrower T4013 wording departed from; Act followed as written).
- s. 75(2) attribution on T3: reported on a separate slip in the contributor's name (Reg. 204(1), T4013) but excluded
  from trust income, s. 104(6) B, s. 111(1.1)(a) s. 3(b) room, s. 104(21.3) net taxable gains, line 28, and AMT. Foreign
  income is reported net of foreign tax in box 25 with no box 34; capital losses appear in brackets on a separate slip
  in box 21 (`ContributorsLossOnASlipOfItsOwn`).
- s. 107(4.1)(b) after a s. 104(4) deemed disposition: reacquisition immediately after the deemed disposition re-engages
  s. 75(2) while the contributor lives, so subsequent distributions still trigger s. 107(4.1).
- s. 107(4.1)(c)(i)'s person is the one the distributed property itself came from: "the person ... from whom the
  particular trust directly or indirectly received the property, or property for which the property was substituted",
  whose existence (d) asks. (b) is the trust's taint ("any property" of it); (c) and (d) follow the property
  distributed, the substitution words tracking its own history (an independent reading, 2026-12-14). So a contributor's
  own shares go back to them at cost though s. 75(2) applies to another's property in the trust, and shares another
  person's gift bought go to a contributor at fair market value. A property received from several persons goes part by
  part (`receivedFrom`, each part's share): proceeds are the cost amount of the parts at cost and the value of the rest,
  and a gain s. 75(2) attributes is its contributors' of the parts at value (a named part is at least the same person's
  contribution, which is of what the trust received from them; the plan books what the calculator attributes). A part no
  `receivedFrom` lists came from someone else, in existence. The alternative not taken: any person s. 75(2) reached on
  the trust's property, which names no one where several contributed.
- Gifted securities and current-year capital losses under AMT (ss. 3(b), 127.52(1)(d), (d.1)): because s. 127.52(1)
  recomputes taxable income under s. 3 assuming ss. 38(a) and (b) are 1/1 and s. 38(a.1) is 3/10, 30% of
  `giftedSecuritiesCapitalGains` nets against 100% of a current-year regular net capital loss in s. 3(b) (floored at
  nil), unlike Schedule 12 Part 1 lines 4–8 which drop a regular net capital loss to nil before adding 30% of line 6.

## Conventions

- Scaling payouts past trust income: when payouts exceed trust income before s. 104(6), every non-s. 75(2) payout is
  scaled by one uniform share `s` (the supremum leaving income non-negative, accounting for retained-dividend gross-up),
  rounded down to the cent per slip box with remaining cents placed by largest remainder (docs/model/conventions.md,
  Splitting an amount at the cent). `EstateT3Slip.incomePayable` records each slip's scaled amounts, and within an
  allocation individual payouts take their cumulative pro-rata share.
- Holding values on non-s. 104(4) days: December 31 uses `yearEndValue`; any earlier day uses `previousYearEndValue`.
- A disposition of some of a holding takes each part of `dividendsOnTheShares` pro rata to its shares: the shares of a
  class are identical properties, their cost averaged the same way (s. 47(1)); each figure is the per-share sum times
  the part's shares disposed, at the cent, half up.
- A winding-up's shares are disposed of when cancelled, at the corporation's dissolution; `windingUp.date` is the day of
  the winding-up's distribution, taken as that day. A distribution of some of the holding on that day comes first (a
  distribution after it is refused): s. 84(2) deems the dividend received "by each person who held any of the issued
  shares at that time", and the law orders nothing within a day, so the T3 takes the projection's order, in which a
  corporation stands through its closing day, dissolved by its end, and a rollout's beneficiary holds the shares from
  the rollout's day (docs/model/projection.md); the winding-up cancels what the trust still holds.
- A winding-up and a distribution are dated within the taxation year, from its first day: January 1, or the day after an
  earlier taxation year ended in the calendar year, at a graduated rate estate's 36 months (s. 249(4.1)) or a lifetime
  beneficiary's death (s. 104(13.4)(a)). One before it was the earlier year's and is refused (a death November 30, 2037:
  the 2040 return's year runs December 1 to 31, so a winding-up on January 1, 2040 isn't in it). A dividend received
  before the year's first day is still given, as what was received on the shares before.
- The same order on any day: the Act orders nothing within a day, and a distribution comes first on its day, as the
  projection has it (the beneficiary holds the shares from the rollout's day and is paid that day's dividends on them).
  A dividend dated a distribution's day is received on the shares the trust still holds after it, never on those
  distributed, so it doesn't reduce their loss under s. 112(3.2), (3.3); a winding-up's own s. 84(2) dividend, and any
  other that day, is received on the shares it cancels; a dividend on the s. 104(4) day is the period's ending with that
  day, the deemed disposition being at its end.
- Defaults: `trustType` defaults to `GRADUATED_RATE_ESTATE`; `individualWhoseDeathIsThatDeath` defaults to true; minimum
  tax carryover (Schedule 12 line 98) claims the maximum allowable under s. 120.2(1); line 34 claims all remaining net
  income (`MOST_THE_YEAR_CAN_USE`); Schedule 11 line 11180 claims the full limit.
- Gifts claimed (`donationsClaimed`): when omitted, `ElectingT3Return` (`LEAST_TAX`) chooses the smallest whole-cent
  claim within 75% of net income that minimizes combined federal and provincial tax for the year, the tax V-shaped where
  the foreign tax credit's room shrinks with the gift credits. It doesn't jump where the minimum tax starts or stops
  applying (which needn't move one way with the claim): a carryover applied (s. 120.2(1)) leaves the tax otherwise at
  least the minimum amount less the foreign tax credit claimed, which the special foreign tax credit is at least (s.
  127.54(2)), so at least the minimum tax (s. 127.5(a)); where the minimum tax applies the federal carryover applied is
  nil, and with it what a province takes off for it (Ontario's s. 15(4) a share of it, s. 15(2) none in such a year).
  `T3Return.leastTaxClaim` searches it on `common.solver.Optimum.lowestLevelled` and proves it: the tax reads the claim
  only through the federal regular gift credit and the minimum amount (when minimum tax or a carryover reads it), then
  (the federal lines held still) a figure each province states of its own lines (Ontario's: the tax after the dividend
  tax credit and the foreign tax credit, both never rising with the claim), so a stretch of claims at one level is at
  one tax and closes whole, and the least claim is the plateau's first cent. Past its 10,000 evaluations (the most a
  tested return took was about 5,100) it claims the least it found and warns `GIFT_CLAIM_NOT_SETTLED` with how much
  lower the tax could still be.
- Net capital losses (`netCapitalLossDeduction`): when omitted, claimed only against kept taxable capital gains
  (preserving beneficiaries' s. 104(21) designations) and capped at net income, ahead of non-capital losses. Excess
  claims given reduce the net taxable capital gains, so s. 104(21) designations proportionally (moving the taxable
  excess to box 26), and are still consumed under s. 111(3)(a)(i.1).
- Line 29 (`incomeAllocations`) and line 28 (`amountsDesignated`): omitted line 29 defaults to `IN_FULL` (line 27 less
  valid line 28). Omitted line 28 defaults to `NOT_ELECTED` (nil); `MOST_THE_LOSSES_CAN_USE` designates nil when line 29
  is explicitly given, and otherwise first consumes any already-claimed given losses past net income (given line 35
  excess via s. 104(13.2), then remaining given line 35/34 excess via s. 104(13.1)) before consuming ungiven net capital
  losses (s. 104(13.2)) and ungiven non-capital losses (s. 104(13.1)) within paid-out gains and other income. Explicit
  s. 104(13.1) designations reduce each beneficiary's income in order: remaining gains, other income, foreign income,
  non-eligible dividends, eligible dividends (floored to the cent on boxes 49/23/25, remainder in box 26, returned
  dividends/foreign income recomputed before s. 104(13.3)).
- s. 104(13.1)'s A, each beneficiary's "share of the income of the trust for the year computed without reference to this
  Act": the trust's income as its own accounts and terms have it, not the Act's, so a gain counts whole (the half is s.
  38's) and a dividend as received. Given (`allocations[].incomeOfTheTrust`) where the terms make it something else (a
  gain that is capital under them is none of it); left out, what the trust paid the beneficiary of its income, none of
  s. 75(2)'s (no s. 104(13) amount, so no designation is shared by it: `incomeOfTheTrust` is refused there). Each
  beneficiary's part is an amount paid them that is deemed not paid, so a designation whose A/B share is more than the
  income paid a beneficiary is refused, as is one where no beneficiary has a share (B nil), and
  `MOST_THE_LOSSES_CAN_USE` stops at the most every share leaves within what was paid (Alex paid $1,000 of gains, $500
  taxable, and Sam $1,000 of other income: of $1,500, Alex's half is $750, past the $500;
  `EstateIncomeTaxValidationTest`). Alex paid $1,000 of gains and $1,000 of other income and Sam $1,000 of gains share a
  $400 designation 2/3 and 1/3; with Alex's share given as the $1,000 of other income and Sam's as nil, all of it is
  Alex's (scenarios `inter-vivos-trust-gains-designated-two-beneficiaries` and
  `inter-vivos-trust-designation-by-the-trusts-own-income`).
- The s. 104(21) designations s. 104(13.2)'s A/B reads, in full: each beneficiary's taxable gains less what s. 104(13.1)
  takes of them, gains first, and, where those fall short of s. 104(13.2)'s C, the shortfall taken back from what s.
  104(13.1) would take of each one's gains, in proportion to it (s. 104(13.2)'s part, first in the order, takes those
  gains in s. 104(13.1)'s place, so the designations are its own A/B × C). The words fix only that each designation is
  at least what s. 104(13.1) leaves and at most the gains paid; the split of the shortfall among beneficiaries is the
  trust's, a convention (alternatives: by the gains paid, or by their income shares).
- s. 20(12) deduction: omitted defaults to `CREDIT_FIRST` (deducts uncovered creditable foreign tax within 15% unless
  doing so increases total tax under AMT); `NOT_ELECTED` deducts nil. Coverage is the return's as filed at the
  deduction, as the individual's (docs/model/personal-tax.md, Foreign tax): the federal credit measured on the whole
  creditable tax as its room, the amount deductible under s. 126(1), the special foreign tax credit and the province's
  credit (TA 2007 s. 21(2) D that deductible amount) on the tax the deduction leaves, the province's counting only what
  it takes off the province's tax, and the rest of the return (the federal tax, so the gift claim, the minimum tax test
  and what follows from it: the excess, the province's additional tax and carryover) on the federal credit as filed, so
  each round is the filed return at its deduction but for line 11180.

## Rounding

- Follows docs/model/conventions.md, A form's precision: every written line of the T3, Schedules 8, 9, 11, 12, T3ON, and
  T3 slips is rounded at the cent, half up (except `incomePayable` and s. 104(19) designated dividend boxes, which round
  down so nothing exceeds income or dividends received), and subsequent lines read written figures. Intermediate bands,
  rates, and shares are unrounded (`WorkingMoney`).
- Cent-level rounding at the AMT boundary can cause minimum tax (and therefore Ontario's TA 2007 s. 21(3) special
  foreign tax credit substitution) to lapse when exact figures differ by less than half a cent.

## Indexing and years

- Available years match stored personal tax tables (`GET /api/v1/estate/income-tax/years`); earlier years are refused
  and later years index by `inflationRate` or `prices` chaining from 2026 unrounded figures (docs/model/conventions.md,
  Published and projected years, and indexing; Ontario's non-eligible dividend credit falls from 2027).
- `taxYearEnd` defaults to December 31; a GRE may end on any day within 36 months of death (its final GRE year ends at
  36 months, s. 249(4.1), followed by a top-rate stub year to December 31); all other trusts end December 31 (except an
  alter ego/joint trust's death year under s. 104(13.4)(a)).
- A stress case's inclusion change (`lawChanges`, the projection's) inside a GRE's taxation year rates each gain on the
  day it was realized, as a corporation's (docs/model/corporate-tax.md, Indexing and years): the return's gains are
  Schedule 1's total and the allocations' parts of it, none with a day of its own, so all of them, and the lower rate's
  tier on the year's net gains, take the rate in force on the year's last day, the request's `year` being the calendar
  year it ends in and a change taking effect on a January 1. A planner's convention, the change being the stress case's.

## In the projection

- Called for family, inter vivos, alter ego, and joint partner trusts (including holdings, rollouts, s. 104(4) days, and
  instalments; docs/model/trusts.md), for a GRE's first year receiving a CPP death benefit (docs/model/estates.md), and
  for a post-death corporate wind-up's estate tax (`SharesAtLastDeath`, docs/model/shares-at-death.md).

## Verification

- Meets docs/model/README.md, How each calculator is verified.
- Published examples: T4013's line 28 designation (`EstateIncomeTaxPublishedExamplesTest`).
- Its comparison with a reference model is retired for its own suite, without Spring (`EstateIncomeTaxTestUtils`): the
  calculator's steps worked from their provisions, the two falls of tax under the minimum tax worked by hand and a sweep
  for no other (`EstateIncomeTaxCalculatorTest`), the request's constraints (`EstateIncomeTaxValidationTest`), the
  carryover's years (`EstateIncomeTaxCarryoverTest`, `EstateTaxationYearsTest`), whole returns worked by hand before the
  engine ran, the request built in Java and the figures each working gives asserted on the response's lines
  (`EstateIncomeTaxWorkedExamplesTest`, the return's rates, gifts, foreign tax, losses, minimum tax, instalments and a
  lifetime beneficiary's death; `EstateIncomeTaxAllocationsWorkedExamplesTest`, the payouts, designations and a
  contributor's; `EstateIncomeTaxDispositionsWorkedExamplesTest`, the 21-year day, distributions and the stop-loss
  rule). Validator refusals are tested directly in `EstateIncomeTaxValidationTest`, while the endpoint keeps
  `invalid-fields` for the 400 error-response shape alongside its wire-contract snapshots (`wire-contract`,
  `wire-contract-slips`, `wire-contract-winding-up`, posted by `ScenarioTest`). The estate's own classes are held to 95%
  branch coverage (96.3% at the retirement) and PIT (docs/testing.md, Coverage and mutation gates); the T3 return they
  hand the year to is the personal tax engine's (`T3Return`, `ElectingT3Return`, `T3Line28`, `PayoutWithinIncome`),
  which this suite covers at 76% of its branches beside that engine's own tests (`ElectingT3ReturnTest`,
  `T3ElectionsGivenTest`, `T3GiftClaimSearchTest`, which brute-force the elections' optimality around kinks and sawtooth
  jumps).
