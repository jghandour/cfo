# RRIF and LIF withdrawal limits

## Scope

- A LIF year before the first stored maximum tables (2026) is refused, on `year` (docs/model/conventions.md, Published
  and projected years). The minimum's factors are those of the Regulations for 2015 and later years: an earlier year is
  refused, on `year` (`FromFirstFactorsYear`), never worked on a later year's factors.
- Not covered: `src/main/resources/scope/personal-registered-withdrawal-limits.json`, the calculator's own exclusions,
  and docs/model/README.md, Scope (locked-in plans under another province's pension law; non-resident Part XIII
  withholding on unlocking).

## Sources

- Income Tax Act s. 146.3(1) ("minimum amount", "retirement income fund") and Income Tax Regulations s. 7308(2)-(4);
  Pension Benefits Standards Regulations, 1985 (PBSR) ss. 20, 20.1, 20.3 (federal LIFs/LIRAs); Ontario Reg. 909,
  Schedules 1.1 and 3 (Ontario LIFs/LIRAs); Legislation Act, 2006 s. 89(6); Interpretation Act s. 28(c) (stored in
  `src/test/resources/law/`).
- Reference data: `reference/registered/lif/<year>/<jurisdiction>.json` (including Statistics Canada November long-term
  bond yield, CANSIM V122487) and locked-in jurisdiction files. No government form gives these limits, so each figure is
  the statute's (`@Statute`).

## How it works

- **RRIF minimum**: Factors come from Income Tax Regulations s. 7308(4), or s. 7308(3) for a `qualifyingFund` (s.
  7308(2): entered into before 1993 with no post-1992 property accepted except from another qualifying fund, or entered
  into later wholly from qualifying funds; differs only at age 71: `1/19` vs. `0.0528`). 2020's minimum is 75% of the
  amount otherwise determined (ITA s. 146.3(1.4)); the response's `minimum.rate` stays the prescribed factor. The amount
  that remains the minimum for the attribution of a spousal fund's payments and for withholding in 2020 (s. 146.3(1.5))
  isn't given (Scope).
- **LIF maximum**: Computed directly as `C / F` rather than read from rounded regulator tables. `F` is the $1/year
  annuity due from January 1 through the end of the year the owner turns 90 (`91 - ageAtYearEnd` payments), using the
  prior November's long-term bond yield (Ontario floored at 6%, Schedule 1.1 s. 6(2); federal unfloored, PBSR s.
  20.1(1)(d)) for the first 15 years and 6% thereafter. In the year of 90, Ontario's maximum is the January 1 balance;
  federally, from age 90 onward, each payment is capped at `valueShare` (100% outside a first-year transfer) of the fund
  value immediately before the payment (PBSR s. 20.1(1)(d.1)).
- **Ontario earnings floor and transfers**: Ontario's maximum is at least the prior fiscal year's investment earnings,
  unrealized gains and losses included (Schedule 1.1 s. 6(1)1; none in the establishment year), plus in the year after
  establishment with a direct transfer from another LIF/LRIF, that transferring fund's prior-year earnings (s. 6(1)2,
  `lastYearTransferringFundEarnings`; a loss there does not reduce the fund's own earnings). The federal law has no
  earnings floor. In the establishment year, the maximum is prorated by months remaining (part month = 1). Transfers
  from another fund reduce the maximum: federally, zero on the part the fund was set up with that had been held earlier
  that year in another fund of the holder of its own kind (`fromAnotherLifAtSetUp`, PBSR s. 20.1(1)(f), s. 20.3(1)(g):
  Kinds of fund); in Ontario, zero for the entire fund in any year money arrives from another LIF or LRIF, directly or
  indirectly, whoever held it (`fromAnotherLif` or `fromAnotherLifAtSetUp`, Schedule 1.1 s. 6(3)). A maximum below the
  RRIF minimum yields to the minimum (`minimumPaid`; the response preserves the pension law's maximum beside it).
- **Unlocking**: A LIF request with `unlocking` returns eligibility and limits for each statutory unlocking path (no UI
  page exposes these inputs; the projection decides whether to use them):
  - *One-time 50% unlocking*: 50%, if applied within 60 days of `transferredInDate` (Schedule 1.1 s. 8(4); PBSR s.
    20.3(1)(n)), of what each jurisdiction's words make it of (`oneTimeUnlock.base`): Ontario's of the transfer-in value
    (`transferredIn`, the balance where left out in the fund's first year, required after it; "the total market value of
    the assets transferred into the fund", determined "as of the date the assets were transferred", s. 8(2.1), (8)),
    less any `oneTimeUnlocked` already taken from that transfer; the federal of the funds in the fund on the day of the
    transfer (`fundsInFund`, the balance where left out in the fund's first year, required after it; "may transfer 50%
    of the funds in that fund"), nil once a transfer was made (`oneTimeUnlocked` given). Ontario has no age test and
    denies it to a transfer from another LIF or LRIF (s. 8(3); Kinds of fund). Federal asks that the fund was
    established in the calendar year the holder reaches 55 or later (PBSR s. 20.3(1)(n), "if the restricted life income
    fund is established in the calendar year in which the holder of the fund reaches 55 years of age or in any
    subsequent calendar year"): the age is the year's difference (`REACHED_IN_YEAR`,
    `DefaultLockedInRules.isOneTimeUnlockAge`) on `transferredInDate`, the fund taken as established by that transfer,
    not on the application (a fund set up in December of the year of 54 has no transfer, though the application falls in
    January of the year of 55).
  - *Small-balance unlocking*: Unlocks once age-eligible and the locked-in total is under the share of the year's YMPE
    (Ontario 40%, less than it; federal 50%, at most it: `smallBalance.ympeShare`, `includesThreshold`; the YMPE grown
    with wages past the stored years), the plan taking it on January 1 (Ontario: age 55 when signed, Schedule 1.1 s.
    9(1), Schedule 3 s. 6(1); federal: calendar year of 55, PBSR ss. 20(1)(f), 20.1(1)(l)). Ontario allows withdrawal or
    tax-free transfer to an RRSP/RRIF (`smallBalance.transferAllowed`); federal allows only a taxable lump-sum
    withdrawal. Unlocking a LIF pays the year's minimum first, and the LIF maximum does not cap it (Schedule 1.1 s.
    6(7)); withholding on a cash withdrawal applies only above the minimum (Reg. 103(4)).
  - *Shortened life expectancy and non-residency*: Both are taxable lump-sum withdrawals (withheld at resident rates),
    never transfers. Non-residency requires 24 months outside Canada (counted under Legislation Act, 2006 s. 89(6) para.
    2 and Interpretation Act s. 28(c): e.g. February 29, 2024 to February 28, 2026). Partial unlocking is allowed only
    for Ontario shortened life expectancy (Schedule 1.1 s. 11(1), Schedule 3 s. 8(1)) and federal non-residency (PBSR s.
    20(1)(e), 20.1(1)(n)); Ontario non-residency and federal shortened life expectancy require taking all. Financial
    hardship isn't a way out the response gives (Scope).
  - *Earliest LIF year*: In Ontario, the year of the earliest pension date if given (Schedule 1.1 s. 5(1)), else the
    year of 55 (s. 5(1.1)); federally, no minimum age.

### Kinds of fund

- `fund` is the kind of life income fund as its jurisdiction's legislation names it, each jurisdiction's list in its
  reference file (`funds`; GET .../jurisdictions offers them), with the kind that has the one-time unlock
  (`oneTimeUnlock.fund`). Federally: `LIFE_INCOME_FUND` (PBSR s. 20.1), which has no one-time transfer, and
  `RESTRICTED_LIFE_INCOME_FUND` (s. 20.3), which has s. 20.3(1)(n)'s 50%; where both may be meant, the request must say
  which (refused on `fund` when unlocking is asked or money from another fund came in at set-up without it). Their
  maximum is the same formula (s. 20.1(1)(d) to (f), s. 20.3(1)(d) to (g)); `fromAnotherLifAtSetUp` is, for each, the
  part from another fund of its own kind of the holder (s. 20.1(1)(f), funds that "had been held in another life income
  fund of the holder earlier in the calendar year"; s. 20.3(1)(g), "in another restricted life income fund of the
  holder"), each jurisdiction's words in its reference file's `lifMaximum` note and the guide. The one field carries
  both: money from the other kind, or from someone else's fund, is under neither paragraph, so the maximum on it is the
  formula's as on any money the fund was set up with, and it is left out of the field. Alex moves $100,000 from a life
  income fund into a new restricted life income fund in March (s. 20.1(1)(g)(i) allows it): the restricted fund's
  `fromAnotherLifAtSetUp` is nil and its first-year maximum is C/F × 10/12 on the whole $100,000; set up instead from
  another of Alex's restricted funds, it would be the $100,000 and the maximum nil. The reverse (a restricted fund's
  money into a life income fund of the holder) the Regulations don't allow (s. 20.3(1)(h)). Not taken: a second field
  for money from the other kind, which no rule reads. Ontario has one kind, `LIFE_INCOME_FUND`, taken when `fund` is
  left out; its field counts money from any LIF or LRIF, whoever held it (s. 6(3)).
- Ontario's exceptions to the one-time unlock (Schedule 1.1 s. 8), each a fact of the transfer the application is for:
  none "if the assets are transferred into the receiving fund from a life income fund or a locked-in retirement income
  fund" (s. 8(3), `unlocking.transferredInFromAnotherLif`) unless that transfer was under "an order under the Family Law
  Act, a family arbitration award or a domestic contract" (`unlocking.fromAnotherLifUnderFamilyLaw`). The year's money
  from another fund (`fromAnotherLif`, `fromAnotherLifAtSetUp`) is s. 6(3)'s, for the maximum: it takes nothing from
  another transfer's unlock. None of a transfer from a variable benefit account is unlocked (s. 8(3.1),
  `unlocking.fromVariableBenefitAccount`), and none of assets "transferred into the receiving fund under subsection 21
  (2) of this Regulation" (s. 8(3.2), `unlocking.fromTransferRequiredIntoLifeIncomeFund`: s. 21(2) has the commuted
  value of a person exercising the entitlement of the Act's s. 73(2) paragraph 2 "transferred into a life income fund");
  the federal rules have none of the three (`allowedForMoneyFromAnotherLifUnderFamilyLaw`,
  `deniedForVariableBenefitAccount` and `deniedForTransferRequiredIntoLifeIncomeFund` in each reference file).

## Readings

- **RRIF/LIF minimum does not transfer tax-free**: The minimum is fixed on the January 1 value (ITA s. 146.3(1)). On a
  transfer to another RRIF, the carrier must retain the year's minimum to pay to the annuitant (s. 146.3(2)(e), (e.1));
  to an RRSP, s. 60(l)(v)(D) deducts only the excess over the remaining minimum. Thus a small-balance transfer out of a
  LIF pays the remaining minimum to the owner first (taxable, no withholding under Reg. 103(4)) and transfers the rest.
  A LIRA (an RRSP) and a LIF in its establishment year have no minimum, so their unlocking transfers whole.
- **Federal small-balance unlocking cannot transfer tax-free**: PBSR ss. 20(1)(f), 20.1(1)(l), and 20.3(1)(l) authorize
  only "paid to the holder in a lump sum", unlike Ontario's "withdraw ... or transfer the assets to an RRSP or RRIF".
  Because the ITA's tax-free rollovers (ss. 146(16), 146.3(2)(e), 60(l)(v)(D)) require a direct carrier-to-carrier
  transfer authorized by the plan's terms, a federal small balance is taxable income when paid (though the holder may
  recontribute within available RRSP room).
- **Federal small-balance boundary**: PBSR ss. 20(1)(f)(i), 20.1(1)(l)(i), and 20.3(1)(l)(i) allow unlocking at "less
  than or equal to 50%" of YMPE (`includesThreshold`). Although Schedule V Form 3 reads "is less than 50%", the
  regulation's substantive rule governs.
- **What the one-time 50% is of**: federally, PBSR s. 20.3(1)(n), "the holder of the fund may transfer 50% of the funds
  in that fund ... within 60 days after the establishment": the funds in the fund on the day of the transfer, in the
  present tense; where the drafter means the opening amount, s. 20.3(1)(d)(ii) says "on the day on which the initial
  amount is transferred into the fund" ($80,000 transferred in, $82,000 on the day of the transfer: $41,000). In
  Ontario, Schedule 1.1 s. 8(2.1)'s own words: "up to 50 per cent of the total market value of the assets transferred
  into the fund", fixed "as of the date the assets were transferred into the fund" (s. 8(8)). Settled by two independent
  readers. Not taken: the amount transferred in for both.
- **One-time 50% unlocking across multiple applications**: Ontario caps it at "up to 50 per cent" of the transfer in,
  whatever the number of applications, so prior `oneTimeUnlocked` amounts reduce the remaining maximum (floored at nil),
  and `oneTimeUnlocked` comes with `transferredIn`. The federal words, "may transfer 50% of the funds in that fund",
  give a single right measured as a fixed share, with no "up to" and no running total (paragraph (m) beside it shows how
  a cumulative right is written: "minus any amount withdrawn in the calendar year under this paragraph"): one transfer,
  so once `oneTimeUnlocked` is given nothing more may move, and no `transferredIn` is asked. Settled by two independent
  readers. Not taken: the federal 50% of the funds less what moved before, or 50% as a running cap.
- **Federal LIF from age 90**: PBSR s. 20.1(1)(d.1) caps "the payment" at the fund value immediately before payment, so
  it is a per-payment `valueShare` cap rather than a January 1 annual cap. In the first year the share is worked exactly
  (the balance less the part from another LIF, s. 20.1(1)(f), over the balance, times the months left and then divided
  by 12, s. 20.1(1)(e)) and shown at a rate's 16 decimals, rounded once.
- **Maximum below minimum**: ITA s. 146.3(1) ("retirement income fund") and Ontario Schedule 1.1 s. 6(6) require paying
  at least the RRIF minimum even when the pension-law maximum is lower; the response reports both.

## Conventions

- A LIF maximum is computed directly as `C / F` rather than read from rounded regulator tables; `F` counts calendar-year
  payments through the end of the year the owner turns 90 (`ageAtYearEnd`).
- An unsupported locked-in jurisdiction is refused, listing the supported jurisdictions.
- In the projection, partial unlocking caps (`shortenedLifeExpectancyWithdrawal`, `nonResidencyWithdrawal`, default all)
  are in `startDate` dollars grown with plan prices and drawn each January 1. A `LIF_MAXIMUM` transfer withdraws the
  gross maximum (withholding out of proceeds); any other transfer draws the smallest gross withdrawal that nets its
  target.

## Rounding

- Minimums and maximums are computed unrounded on the balance and rates, then written at the cent: the minimum rounded
  **up** (so paying it satisfies ITA s. 146.3(1)), and the maximum rounded **down** (so paying it stays within the
  pension law's cap). Neither statute specifies rounding.

## Indexing and years

- RRIF minimum factors (Reg. 7308(3), (4)) are not indexed.
- A LIF's rate is the prior November's long-term bond yield (Ontario floored at 6%) from
  `reference/registered/lif/<year>/<jurisdiction>.json`; years after the last stored file hold its yield.

## In the projection

- An RRSP converts to a RRIF (and a LIRA to a LIF) on December 31 of its rule's year (latest December 31 of the year the
  owner turns 71, ITA s. 146(2)(b.4)). That year remains the RRSP/LIRA year (no minimum; one-time 50% unlocking occurs
  on that December 31, uncapped by the maximum under Schedule 1.1 s. 6(7), the fund taken as established by the transfer
  that day, its balance then both what was transferred in and the funds in the fund); the first minimum and LIF maximum
  (with nil prior-year earnings) apply the following year.
- Accounts whose owner dies in or before the conversion year do not convert and are settled at death as an RRSP/LIRA. A
  conversion date given as an age, a date or a youngest dependant's age that falls after the year the owner turns 71 is
  refused, on the rule's `converts` (`ValidConversions.checkDate`: "must fall in {deadline} or earlier"), and one given
  as an age that is below the jurisdiction's earliest LIF age is refused on `converts.age` (`LifConversionAllowed`). A
  date that comes out otherwise (following an event or another conversion) past 71 is held to that year, and a LIF's
  before `earliestLifYear` is moved to it, each with a `CONVERSION_AT_DEADLINE` or `CONVERSION_AT_EARLIEST` warning
  (`DefaultAccountConversions.conversion`, `PlanEvents.conversionWarnings`).
- A locked-in account's kind of fund is the plan's (`lockedInFund`, required where the jurisdiction has more than one:
  federally a LIRA becomes, at its conversion, the life income fund or the restricted life income fund the plan names),
  and the projection sends it with every request; `unlockAtConversion` moves the one-time share only where that kind has
  it.
- For a federal LIF, the projection assumes establishment at or after age 55 for one-time unlocking and never asks for a
  first-year prorated maximum (all projection LIFs convert from LIRAs on December 31), so `valueShare` is always 100%.

## Verification

- Verified against the published RRIF and LIF tables (`src/test/resources/published/withdrawal-limits/`,
  `WithdrawalLimitsPublishedExamplesTest`: CRA's and Finance's 2015 factors, FSRA's and OSFI's 2026 maximums),
  pure-JUnit tests worked from the Act and the two pension regulations before the engine ran
  (`WithdrawalLimitsCalculatorTest`: the minimum's factors, 2020's 75% and the years refused; each jurisdiction's
  maximum, its earnings floor, first year and money from another fund; the federal share from 90; each way out of a
  locked-in account and every refusal; rule combinations neither stored jurisdiction has, on a stand-in's file;
  `LockedInAgeTest`), its worked examples (`WithdrawalLimitsWorkedExamplesTest`: whole cases worked by hand where a
  LIF's first year, money from another fund, the year of 90 or the RRIF minimum meet its maximum, and the one-time
  unlock where the fund's kind, its year of establishment or a family law transfer decide it), with validator refusals
  tested in `WithdrawalLimitsCalculatorTest` while the endpoint keeps its JSON-reader `invalid-*` scenarios for the 400
  response's shape, all held to JaCoCo branch coverage of 95% or more and PIT mutation testing, and the outside-in
  statute manifests (`tools/citations/manifests/`: ITA s. 146.3, Regulations s. 7308, PBSR ss. 20 to 20.3, Ontario's
  regulation's Schedules 1.1 and 3 and s. 21(2)). A jurisdiction's provisions are cited where its rules are, in its
  reference file's sources. Its exclusions are in `src/main/resources/scope/personal-registered-withdrawal-limits.json`.
