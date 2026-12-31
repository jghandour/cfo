# Capital property

## Scope

- Covered: capital-property loss rules for individuals, corporations, and personal trusts
  (`POST /api/v1/capital-property`, `capital-property` tool; no page) — an individual's superficial loss and cost-base
  addition (ITA ss. 40(2)(g)(i), 53(1)(f), 54), a corporation's or trust's suspended loss and realization (ss.
  40(3.3)–(3.5)), and affiliation rules (s. 251.1), reporting onto T1 Schedule 3, T2 Schedule 6, and T3 Schedule 1.
- Not covered: `src/main/resources/scope/capital-property.json`, the calculator's own exclusions (rights and options to
  acquire, partnerships, a trust as another trust's beneficiary or a registered plan's holder, the other dispositions s.
  54 (c) to (h) set aside, exchanged or redeemed shares, depreciable property, the other times s. 40(3.4)(b) realizes a
  loss, control in fact, and each form's descriptive columns), and docs/model/README.md, Scope.

## Sources

- Income Tax Act ss. 40(1), (2)(g), (3.3)–(3.5), 47(1), 53(1)(f), 54 "superficial loss", 87(2)(g.3), 88(1)(e.2),
  104(13.4)(a), 112(3), (3.01), (3.2), (3.3), (3.31), (3.32), (6.1), 248(12), 251.1 (`src/test/resources/law/`).
- T1 Schedule 3 (2025) and Guide T4037 (2025, "Superficial loss"); T2 Schedule 6 (2024); T3 Schedule 1 (2025)
  (`src/test/resources/forms/`).

## How it works

- Gain or loss: proceeds less ACB and outlays from the owner's records (s. 40(1), incorporating s. 47(1) averaging and
  prior superficial-loss additions). Property type (`properties`: share, mutual fund trust unit, or bond) routes
  dispositions to T1 Schedule 3 (13199/13200 or 15199/15300), T2 Schedule 6 (Part 1 line 160 `section112Adjustment` for
  the year's s. 112(3) share-loss adjustments in dollars and line A `sharesGainOrLoss` as column 8 rounded per row plus
  line 160, Part 3 C, or Part 4 D, beside exact-cent `capitalGainsOrLosses`), and T3 Schedule 1 (line 3: 1031/1032, or
  line 4: 1041/1042).
- T2 Schedule 6 is by the corporation's taxation year (s. 249(1)(a)), not the calendar year: `Corporation.taxYearEnd`
  (T2 line 061, a `MonthDay`; left out, December 31) gives the year end each year, and a row's `taxYearEnd` is its last
  day, its `year` the calendar year that day is in (s. 249(1.1): a taxation year referred to by a calendar year is the
  one that coincides with or ends in it). A day is in the year ending on the first such date on or after it. The
  `MonthDay` is the date every year: `--02-28` is February 28 even in a leap year, `--02-29` is February's last day (the
  28th in a year that isn't a leap year). A suspended loss realized (s. 40(3.4)(b)) is in the year of the day it is
  realized, not of the disposition's.
- Substituted property (s. 54 "superficial loss" (a)–(b), s. 40(3.3)(b)–(c)): identical property acquired by the seller
  or an affiliated person from 30 days before to 30 days after the disposition and still owned at the end of that
  period. Holders include individuals, corporations, personal trusts, and registered-plan trusts (RRSP, RRIF, LIF, TFSA
  — owned by their majority-interest beneficiary under s. 251.1(1)(g)).
- Affiliated persons (s. 251.1(1), (4)(a)): spouses (a); a corporation and its controlling person or affiliated group
  members and their spouses (b); two corporations whose controlling persons or minimal controlling groups are affiliated
  (c), a corporation one person controls not being controlled by a group that person is in ((c)(ii), (iii) read "a group
  of persons", and s. 256(1.2)(b)'s deeming is s. 256's alone); a trust and its majority-interest beneficiaries and
  their non-(g) affiliates (g); and two trusts with affiliated or s. 251(6)-connected contributors and matching
  majority-interest beneficiaries/groups (h). Control is by votes (directly or through controlled corporations,
  `common.affiliation`, docs/model/association.md). Paragraphs (b), (c), and (h) are iterated to a fixed point;
  registered-plan trusts participate in (h) as single-beneficiary, single-contributor trusts, and read (g)(ii) without
  (g) so another personal trust's links do not bridge through them.
- Personal trusts: a trust's loss is suspended like a corporation's (s. 40(3.3)(a)) and reported on `t3Schedule1`
  (excluding its s. 104(4) deemed disposition `atDeath`, which belongs on Form T1055). The death of a lifetime
  beneficiary of an alter ego, spousal, or joint partner trust (`lifetimeBeneficiaryDateOfDeath`) ends its taxation year
  at day-end and starts a new one the next day (s. 104(13.4)(a)), splitting `t3Schedule1` by `taxYearEnd`.
- A share's loss (s. 112(3)): a disposition's `dividendsReceived` on the shares come off it first, never past nil
  (`capital.ShareLoss`): a person's the lesser of their capital dividends and the loss less all their taxable dividends
  ((a)); a corporation's taxable dividends to the extent deductible under s. 112 (`deductibleUnderSection112`), capital
  dividends and life insurance capital dividends ((b)); the response's `lessDividendsReceived`. A qualified dividend (s.
  112(6.1): any but a s. 84(3) dividend, a person's s. 84(3) dividend, a corporation's from another private corporation)
  is left out where the dividend's `fivePercentOrLessOfEachClassOwned` ((3.01)(a)) and its `ownedSince`, the shares it
  was received on acquired 365 days or more before the disposition ((b)) are both given; either not given, it counts. A
  registered plan's disposition, or one of a property that isn't a share, with dividends is refused.
- A personal trust's loss on a share (s. 112(3.2), or (3.3) where the disposition gives `deemedDispositionGain`, the
  shares acquired because of s. 104(4)): its dividends come off it through the T3 calculator's rule
  (`capital.TrustShareLoss`, docs/model/estate-tax.md), never past nil. Each dividend says whether the trust designated
  it to a corporation, partnership or trust (`designatedToACorporationPartnershipOrTrust`, s. 104(19), (20)) or kept it
  or designated it to an individual. (a): the lesser of the capital dividends and the loss past the taxable dividends
  kept or designated to individuals ((A), (B)) and those designated to others that are qualified, on shares owned
  throughout the 365 days and with less than 5% of each class owned (`lessThanFivePercentOfEachClassOwned`, (C)); past
  (3.3)'s half of the lesser of the loss and the s. 104(4) gain, or, for a graduated rate estate's shares acquired as a
  consequence of the death and disposed of in its first three taxation years (`Trust.graduatedRateEstate`,
  `capitalGainAtDeath`), (3.2)(a)(iii)'s half of the lesser of the loss and the individual's gain at the death (the half
  the capital property rules file's `capitalDividendStopLossShare`, `tax/capital/federal.json`, which the result's
  tables then list). (b): the taxable dividends designated to others, and under (3.2) the life insurance capital
  dividends so designated. (3.31) leaves a qualified dividend out of (a)(i) and (3.2)(b)(ii), and (3.32) out of (b)(i),
  where 5% or less of each class was owned (`fivePercentOrLessOfEachClassOwned`: the trust, the beneficiary and its
  persons not at arm's length for a designated one; the trust and its own for another) and the shares were owned
  throughout the 365 days (`ownedSince`), less than 5% established (`lessThanFivePercentOfEachClassOwned`) standing for
  5% or less in (3.32)(a), whose persons are (C)(II)'s; (3.32) also where an individual received it
  (`receivedByAnIndividual`). The 365 days of a disposition s. 104(4) deems (a trust's `atDeath`) end with its day,
  which it is at the end of: shares acquired on or before the day 364 days before it were owned throughout them
  (`ShareLoss.ownedThroughoutToTheEndOf`); another's as s. 112(3.01)(b)'s below. A trust's s. 84(3) dividend is
  qualified where received by the trust ((A): kept, or any but a taxable dividend, since s. 104(19) alone deems a
  designated dividend not received by the trust for s. 112, s. 104(20) deeming nothing about receipt: a designated life
  insurance capital dividend is the trust's received), designated to an individual, to a private corporation from
  another private payer (`designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation`;
  `paidByAPrivateCorporation` is a corporation's own (b)(ii) alone, refused on a trust's), to a trust that doesn't
  designate it (`designatedToATrustThatDoesNotDesignateIt`) or a partnership of such members
  (`designatedToAPartnershipWhoseMembersQualify`), or received by an individual (s. 112(6.1)(b)(iii)). A capital
  dividend is never given as designated: s. 104(20) designates it, but (b) takes none and (a)(i) counts it all the same,
  so its designation moves only whose 5% test (3.31)(a) asks, which `fivePercentOrLessOfEachClassOwned` gives. These
  fields, and `deemedDispositionGain`, are refused on another owner's disposition, `capitalGainAtDeath` on another than
  a graduated rate estate's or with `deemedDispositionGain`.
- Order: s. 112(3) deems the loss before s. 40(2)(g) and (3.4) read it: a superficial loss is "the taxpayer's loss from
  the disposition" (s. 54), the loss as (3) deems it, and the loss s. 40(3.4)(b) realizes is the one "determined without
  reference to paragraph 40(2)(g) and this subsection", (3) not among them. So the superficial or suspended part is of
  the loss left after the dividends, and the cost addition (s. 53(1)(f)) that part.
- A trust's loss on the plan's corporations' shares it holds (its distributions, s. 104(4) days, windings-up) is worked
  on its T3 by the same rule (docs/model/estate-tax.md); this calculator's windings-up work no holder's gain or loss.
- Superficial loss (individuals): disallowed (s. 40(2)(g)(i); never on a death disposition, s. 54 (c)) and added to the
  ACB of the substituted units held at period-end (s. 53(1)(f)); a registered plan's share adds to no taxed cost
  (T4037).
- Suspended loss (corporations and trusts): disallowed with no ACB addition (s. 40(3.3)(a), (3.4)(a); never on s. 54 (c)
  dispositions including `atDeath`). Each unit's share of the loss is realized by `transferorId` immediately before the
  first 30-day period begins in which neither the transferor nor an affiliated person owns that unit's substitute or
  identical property acquired after the day 31 days before the period starts (s. 40(3.4)(b)(i)). Candidate period starts
  occur after a trade, at a year boundary, and on the 31st day after an acquisition. The substituted property is what
  the transferor or a person affiliated with it then acquired in the disposition's period (s. 40(3.3)(b)); units another
  person acquired in it, affiliated only later, are identical property at most ((i)(B)). Any remainder is realized on a
  winding-up that begins after the disposition ((v)(B): "the first time, after the disposition"; one begun before it
  realizes nothing, a day's windings-up coming after its trades), unless s. 88(1) applies (`WindingUpIntoParent`,
  docs/model/corporate-tax.md), which transfers accounts and suspended losses to the parent (ss. 88(1)(e.2),
  87(2)(g.3)).
- State and horizon (`statesOn`, `affiliatedOwnersOn`, `thirtyDayPeriodsEndingBy`): each requested `statesOn` date
  returns the unrealized loss, covered units, `affiliatedOwners` holding blocking substitutes/identical units, and
  active acquisitions so a later request can open from that state (`lossesWorkedOutThrough`). Only 30-day periods ending
  on or before `thirtyDayPeriodsEndingBy` are tested; a `statesOn` date later than 30 days before
  `thirtyDayPeriodsEndingBy` is refused. Units still covered at every period start before a non-s. 88(1) winding-up on
  or before the horizon realize at that winding-up; units uncovered in an incomplete earlier period stay unrealized
  until later trades resolve which trigger came first.

## Readings

- Share classes (`corporations`, `windingUps[].shareClasses`): s. 251.1(3) control and s. 88(1)'s parent are drawn from
  votes and issued shares, so no class's `fairMarketValuePerShare` is read, and one left out is never asked.
- Substituted property tracked by account: ss. 54(b), 40(3.3)(c), and 40(3.4)(b)(i)(A)–(B) distinguish the substituted
  property from other identical property; s. 47(1) pools ACB only across a taxpayer's accounts. Accounts therefore
  distinguish holdings, while within an account identical units are tracked by lowest balance since acquisition.
- No affiliation after death: s. 251.1(1) tests live relationships, control, and trust interests; after a person's
  `dateOfDeath` (at day-end, after that day's trades), the deceased is affiliated with no one (including themselves). A
  sale at a loss within 30 days before death is therefore not superficial, and a suspended loss's 30-day period may
  begin the day after death.
- Taker acquires at death (ss. 70(5)(b), 70(6)(d)): an account's `acquiredAtDeathById` (and `acquiredAtLaterDeaths` for
  chained deaths, ordered via `SameDayDeaths` when on the same day; conflicting cycles are refused) becomes owner at
  day-end; `atDeath` dispositions move no units, so the taker inherits substituted-property status (s. 40(3.4)(b)(i)(A))
  and their acquisition counts for their own superficial-loss tests. Registered-plan accounts name no taker (property is
  the trust's, not capital property under s. 70(5)(a)).
- Trust affiliation groups (s. 251.1(1)(h)(iii)): "a" majority-interest group of each trust need not be symmetric across
  directions (unlike (c)(iii)), and (h) reads "affiliated" across the whole subsection, while (g)(ii) excludes (g) but
  keeps (h). A minimal majority-interest group (s. 251.1(3)) requires combined interests over 50% with no redundant
  member (every discretionary family-trust beneficiary is a group of one under (4)(d)(i)).
- Unit-by-unit substitution: each disposed unit is matched against the lesser of units acquired in the 61-day window
  while affiliated and units owned at window-end while affiliated; acquisitions are not consumed across separate
  dispositions.

## Conventions

- Security type defaults to shares when omitted.
- A corporation's taxable dividend whose `deductibleUnderSection112` isn't given counts whole (s. 112(1) deducts the
  whole of a taxable dividend from a taxable Canadian corporation): a convention for a fact not given, the part
  deductible being the corporation's T2 Schedule 3's.
- Days, not hours: a 30-day period starts just after a trade or at a day's first instant (immediately before = prior
  day) and runs through its 29th day after (30 calendar days inclusive). Within a day: trades in request order, then
  windings-up, then end-of-day deaths/statements.
- s. 112(3.01)(b)'s 365 days, by the day (`ShareLoss.ownedThroughout`): shares acquired on the day 365 days before the
  disposition count as owned throughout the 365 days that ended immediately before it (a day's acquisition taken at its
  first instant, as the 30-day periods' days are), so they're owned throughout from then; acquired the next day, not.
  Days, not a year: a period with a February 29 starts the day after the same date a year before. A convention: the law
  reads instants, the plan has days. A trust's s. 104(4) disposition, at the end of its day, has 365 days that end with
  that day, so a day later: acquired on the day 364 days before it counts.
- A trust's s. 104(4) disposition (`atDeath`) moves no units (`HeldProperty.reacquiredByItsTrust`): the trust is deemed
  "to have reacquired the property immediately after", so it owns them through the day and no 30 days without them (s.
  40(3.4)(b)(i)) begin at it; a loss its units keep suspended, its own or an affiliated person's, stays so (an
  independent reading, 2026-12-14). A person's deemed disposition at a death their account doesn't pass at takes the
  units off: s. 70(5)(a) has no reacquisition, and the deceased owns nothing after.
- Shares passed on at a death are their heir's from the day after it (`PersonsExcludedDividends`; s. 70(5)(b), (6):
  acquired at the time of the death, which the plan puts at its day's end), so (b) holds for the heir 365 days after
  that day; a rollout's beneficiary's from the rollout's day, a freeze's new shares from the freeze's day.
- Annual affiliations: a year's affiliation facts hold all year, taking effect at January 1 (so a realization triggered
  by a year-boundary change is dated December 31 of the prior year). Omitted years inherit the nearest prior year (or
  first year); closed corporations keep their last year's holdings with the asked year's spouses.
- Carried-in suspended losses (before the first trade) treat all opening holdings as potential substituted property,
  realized whole unless unit counts are supplied. Nothing realizes after the last trade if substitutes remain owned.

## Rounding

- Follows docs/model/conventions.md, A form's precision and Splitting an amount at the cent: proceeds, ACB, outlays,
  gains/losses, and s. 40(3) deemed gains are written at the cent, half up. Superficial-loss additions are split among
  taxpayers (one ACB pool per s. 47(1), including registered-plan trusts) by substituted units using largest remainder
  (tie to more units, then first acquisition), then across a taxpayer's accounts the same way.
- Suspended-loss partial realizations compute the remaining unrealized share of the loss at the cent (working unrounded
  first) and realize the difference, so parts sum exactly to the loss (if remaining rounds to nil, the rest realizes
  then). T1 Schedule 3 and T3 Schedule 1 are at the cent; T2 Schedule 6 rows and totals (A, C, D) are rounded to whole
  dollars, with exact cent totals provided alongside in `capitalGainsOrLosses`.

## In the projection

- The projection supplies `investments[].type` (defaulting to shares), annual spouses (`LifeEvents.affiliatedSpouses`:
  married until divorce, common-law until 90 days apart), trust contributors and majority-interest groups
  (`TrustAffiliations`, `MajorityInterest`, `Affiliations`, including estates whose contributor is the deceased under s.
  248(8)), and December 31 deaths (`AccountsAtDeath`, `PropertyTrades.passesAtDeath`, `TrustYears`), merging multi-year
  chains across deaths.
- A sale at a loss of a share in the projection gives the taxable and capital dividends received on what it sold
  (`PropertyTrades.dividendsTaken`, `planning.investment`, a person's and a corporation's alike): each holding's
  eligible and other dividends from each growth, kept by lot, a lot the shares acquired on a day (a purchase, a
  reinvestment, what a taker acquires at a death). A sale takes its part of every lot alike: the units of a property are
  identical and none is identified as the ones sold (the owner's decision, the law naming none: s. 47(1) averages their
  cost and s. 112(3.01)(b) asks of "a share"; the alternatives were first in, first out, which would make the oldest
  lots, those likeliest held 365 days, go first, and the lots most favourable to the seller, which no rule supports); a
  disposition deemed at a death, all of them. The lots last through the plan: each year's trades open with the lots the
  year before left (`TradeRecord.lotsLeft`, each published year replayed from the last's, kept while its trades are the
  same), so a dividend counts however many years before the sale it came. What's held on the start date opens as its
  investments give it: a lot on each one's `ownedSince` (left out, the start date: not established), with its
  `taxableDividendsReceivedBefore` and `capitalDividendsReceivedBefore` (left out, none), by its share of the property's
  value. Each lot's dividends go with their `ownedSince`, at the cent; the lots of a disposition the 365 days tell alike
  (owned throughout them or not, and for a trust's s. 104(4) disposition the same of the 365 days ending with its day)
  go as one dividend of each kind, their amounts added, on the latest of their days (`ownedSince`: the latest
  acquisition of shares acquired on several days), so a request carries a few dividends a sale where it would carry one
  a lot (`CapitalPropertyRequests.together`): the calculator only adds the amounts it counts, so each figure is the
  same. And (3.01)(a) from the investment's `moreThanFivePercentOfAClassOwned` (left out, 5% or less: a portfolio's
  holding of a public corporation). A corporation's taxable dividends count whole (s. 112(1) deducts its portfolio
  dividends, all from Canadian corporations); a person's come off their loss only through the capital dividends received
  before the plan ((a)(ii)), the plan's holdings paying none. A trust's sales give its taxable dividends apart by
  whether it designated them to a corporation (s. 112(3.2)(b)): of each year's dividends from its holdings, the part its
  December 31 payouts designate to the plan's corporations, each type apart (s. 104(19) designates a portion of a
  dividend, which keeps its type, and the T3 designates an amount of each type, boxes 49 and 23: each eligible dividend
  takes the corporations' share of the year's eligible dividends, each other one their share of the others, the owner's
  decision: s. 104(19) names no dividend the designation comes from, so each type's pool is split pro rata; the
  alternatives were the year's dividends pooled across types, which s. 104(19)'s "portion of a taxable dividend" keeping
  its type rules out, or the designation traced to particular dividends, which the T3 doesn't record; s. 75(2)'s parts
  the contributor's). Its (3.31), (3.32) tests come from the same `ownedSince` and `moreThanFivePercentOfAClassOwned`
  (on a trust's holding: the trust, its corporate beneficiaries and their persons not at arm's length),
  (3.2)(a)(ii)(C)'s less than 5% from those and `exactlyFivePercentOfAClassOwned` (exactly 5% is not more than 5%, and
  not less). Before the plan, a trust's listed investment gives its dividends kept or designated to individuals
  (`taxableDividendsReceivedBefore`), its capital dividends, those designated to a corporation, partnership or trust
  (`designatedToCorporationsPartnershipsOrTrustsBefore`) and, for shares reacquired at its last s. 104(4) day before the
  plan, that day's gain on them (`deemedDispositionGain`: (3.3) applies, the figures then those since the day); the gain
  goes with the lots as the dividends do, a disposition taking its part (a convention: a disposition's shares taken
  together, as their dividends are, so a sale of shares reacquired then and shares bought since takes (3.3) whole).
  After a s. 104(4) day in the plan the lots start again with nothing received, and the sales take (3.2): (3.3)'s
  figure, since the plan's holdings pay no capital dividends ((a) and (iii) nil) and no life insurance capital
  dividends. What the rule takes off a sale's loss is a gain more of the trust's, each transfer's part by its share of
  the sale (s. 75(2)); off the s. 104(4) day's deemed disposition, a gain more of the day's
  (`Denied.lessDividendsReceivedDeemed`), each transfer's part by its share then, the T3 working the same reduction on
  each property (docs/model/trusts.md). A registered plan's sales give none, and an investment there, or one whose
  `type` isn't a share, giving any of these facts is refused (`ShareLossFactsWhereTheyApply`, as the calculator refuses
  a disposition's dividends there), a trust's own on another owner's investment, and `deemedDispositionGain` where the
  trust had no s. 104(4) day before the plan. What (3) takes off a corporation's loss is added back with its denied and
  suspended losses for its CDA (`PropertyTrades.Denied.byDay`), its row reporting it beside the realized loss its
  accounts booked (`lessDividendsReceived`), so its Schedule 6 follows from them; a person's, with their superficial
  losses to the loss the account booked (`Denied.losses`), so the booked Schedule 3 lines agree with the calculator's.
- The projection files the calculator's T1 Schedule 3, T2 Schedule 6 (reading cent-level `capitalGainsOrLosses` for T2
  and CDA; docs/model/projection.md), and T3 Schedule 1 (including rollout suspended losses; docs/model/trusts.md),
  reusing answers across a newer horizon only when all losses are settled (`PropertyTrades.Realizations.settled`).

## Verification

- Meets docs/model/README.md, How each calculator is verified.
- Published examples: none (Guide T4037 provides no worked superficial-loss figures).
- Its reference model is retired for its own suite, without Spring (`CapitalPropertyTestUtils`): each rule worked from
  its provision (`CapitalPropertyCalculatorTest`, `CapitalPropertySuspendedLossTest`, `CapitalPropertyAffiliationTest`),
  the constraints, validator refusals, and the normalizer (`CapitalPropertyValidationTest`), its parts
  (`CapitalPropertyPartsTest`, `ShareLossTest`, `TrustShareLossTest`), and whole cases worked by hand before the engine
  ran (`CapitalPropertyWorkedExamplesTest`); a request opened from an earlier one's states answers as the whole history
  does (`CapitalPropertySuspendedLossTest`). The endpoint keeps its wire-contract snapshots and one `invalid-*` scenario
  (`invalid-unknown-account`) for the 400 error-response wire shape. Held to 95% branch coverage (97.1% at its
  retirement) and PIT (docs/testing.md, Coverage and mutation gates).
- `CapitalPropertyRequestsChecks`, `CapitalPropertyRequestsTest`, and `RolloutLossReleaseTest` verify projection wiring
  and schedules.
