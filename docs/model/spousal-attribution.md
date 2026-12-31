# Spousal attribution

## Scope

- Covered: one taxation year of property transferred or lent to a spouse or common-law partner (or to a trust in which a
  designated person is beneficially interested) and substituted property (`POST /api/v1/personal/spousal-attribution`,
  the `personal-spousal-attribution` tool; no page) — attributed income (ITA s. 74.1(1)), attributed capital gains and
  losses (s. 74.2(1)), trust attribution (s. 74.3(1)), reversionary-trust attribution (s. 75(2)), and low-interest loan
  attribution (s. 56(4.1)), reported by T1 and Schedule 3 lines alongside what remains with the recipient.
- Not covered: docs/model/README.md, Scope.

## Sources

- Income Tax Act ss. 9(3), 12(1)(m), 56(4.1)–(5), 74.1, 74.2, 74.3, 74.5, 75(2), 82(1), 104(13), (19), (21), 108(5),
  248(5)(a) (`src/test/resources/law/`).
- T1 lines 12100 and 22100; T5 boxes 24, 10, 15, and 16; Schedule 3 lines 13200, 15300, and 17600; CRA Interpretation
  Bulletin IT-511R (`src/test/resources/forms/it-511r-1994-02.txt`).

## How it works

- Direct attribution: an earning on a day within an attribution period (transferor resident in Canada and recipient
  their spouse; ended by death, resuming if the transferor returns to Canada) attributes its income unless living
  separate and apart by reason of breakdown (s. 74.5(3)(a)), and its capital gain or loss unless living apart with a
  joint s. 74.5(3)(b) election; the remainder stays with the recipient (ss. 74.1(1), 74.2(1)(e)). Earnings in the
  recipient's split income keep their income (s. 74.5(13) excludes ss. 74.1(1) and 74.3(1)), but s. 74.2(1) still
  attributes capital gains and losses. Where the earning gives `loan` (`DirectLoan`, for property lent directly to the
  spouse) and `interestRate` is at least the lesser of `prescribedRate` when the loan was made and `armsLengthRate`
  (where known, s. 74.5(2)(a)), with `interestPaid` true for the year and each preceding taxation year within 30 days
  after year-end (s. 74.5(2)(b), (c)), neither ss. 74.1(1) income (and s. 20(1)(c) carrying-charge deductions) nor s.
  74.2(1) gains/losses attribute (`DirectLoan` applies only outside `ThroughTrust`; trust loans use
  `ThroughTrust.Loan`). Capital dividends have no line (not included in income, s. 83(2)(b)). Gains and losses are taken
  and returned before inclusion (as Schedule 3 reports them) and netted into (a) net gains or (b) net losses.
- Mixed holdings (`Holding`): where identical property was funded by several contributions (s. 248(5)(a), IT-511R ¶27),
  each figure is shared across `parts` by normalized weights; the property's part is the sum of `propertysParts`, and
  `partsOfTheHolding` returns every part (including the owner's own). `Earned.deemedAnothersIncome` caps what moves of
  the property's part by what another individual's attribution already deemed theirs (s. 74.1(1)).
- Trust income attribution (s. 74.3(1)(a)): the designated person's income from the lent/transferred property (D) is the
  lesser of (i) their non-split-income trust distributions under s. 12(1)(m) (excluding s. 104(21) designated gains) and
  (ii) the trust's income from the property before s. 104(6)/(12) × `(i) / (total designated persons' income)`. Trust
  income from the property sums interest, dividends (actual if designated under s. 104(19), grossed up under s. 82(1)(b)
  if not designated), foreign income, and taxable fund capital gains, less carrying charges (s. 20(1)(c)) and excess
  foreign tax over 15% (s. 20(11)), floored at nil. Requests that read tax tables (fund gains, foreign tax, or
  undesignated dividends) refuse years before the first stored table (docs/model/conventions.md, Published and projected
  years, and indexing); otherwise any year is answered. With `ThroughTrust.payers`, D is allocated to earnings by each
  payer's property-income share (capped at each payout's amount, excess spilled over), and carrying charges/foreign tax
  follow their payer's income; without payers, D is allocated by earning share of (i). s. 74.1(1) then attributes each
  earning by its day.
- Trust capital-gain attribution (s. 74.3(1)(b)): for a spouse (not a minor, as s. 74.2 reaches only spouses), the
  lesser of (i) non-split-income designated gains (line 17600) and (ii) the trust's net capital gains from disposing of
  the property (not shared across designated persons) is deemed a gain for s. 74.2(1), tested on the trust's year-end
  date.
- Reversionary trusts (s. 75(2)) and low-interest loans (s. 56(4.1)):
  - A transfer subject to a s. 75(2) condition (reversion, determination of beneficiaries, or consent to disposition)
    attributes its share of trust income/loss and capital gains/losses directly to the contributor while alive and
    resident in Canada (excluding split income, s. 74.5(13)), reported in `deemedIncomeOfThePerson`,
    `deemedCapitalGainOrLossOfThePerson`, and `holdingShareReached` (exact `Ratio` across s. 75(2) holdings).
  - A loan bearing at least the lesser of the prescribed rate when made and `armsLengthRate` with interest paid within
    30 days of each year-end is exempt (ss. 74.5(2), 56(4.2)). Other loans and non-s. 75(2) transfers fall under s.
    74.3; a loan with a main purpose of income splitting also triggers s. 56(4.1) for non-arm's-length beneficiaries
    while the lender is resident (excluding split income, s. 56(5), and excluding the portion s. 74.1 applies to or
    would apply to but for s. 74.5(3)), reported in `creditorsIncome`.

## Readings

- Fund capital gains distributions (s. 104(21), line 17600): treated as income from the property under s. 74.1(1) (not a
  disposition gain under s. 74.2(1)) because s. 104(13) includes them in income, s. 104(21) deems them a gain only for
  ss. 3 and 111, and s. 9(3) excludes only gains from disposing of the units themselves; s. 108(5) does not affect ss.
  74.1–75. Only s. 74.3(1)(a)(i) omits them because it references s. 12(1)(m).
- Split income and s. 74.3(1): because s. 74.5(13) takes split income out of s. 74.3(1), split-income payouts are
  excluded from (a)(i) and (b)(i).
- s. 75(2) precedes s. 74.3(1)(a)(ii): income deemed the contributor's under s. 75(2) is not the trust's income for
  (a)(ii). A loan is never held on s. 75(2) conditions (a debt owed back is not the property reverting).
- Mixed-share s. 104(19) designations: because the Act does not trace which shares a partial designation covers, each
  property's undesignated share follows the dividend's overall undesignated ratio.
- Allocating D across multiple properties for s. 56(4.1): D is apportioned across properties s. 74.3 reaches in
  proportion to the beneficiary's own income from each (measured at actual dividend amounts before gross-up, since a
  gross-up cannot be paid out), capped at each payout's amount.
- Carrying charges and foreign tax alone follow the attributed share of the income they relate to (by payer if keyed,
  else overall).
- Accrued income (such as interest) is dated and split at period boundaries by the caller ("relates to the period").

## Conventions

- In the projection, `livingApartElection` (s. 74.5(3)(b)) defaults to not elected (the owner's convention).

## Rounding

- Follows docs/model/conventions.md, Splitting an amount at the cent and A form's precision: mixed-holding shares use
  largest remainder (losses mirrored by negating positive shares; ties to larger weight, then first listed). Trust
  income under s. 74.3(1)(a)(ii), `holdingShareReached`, and `creditorsIncome` shares are worked exactly (`Ratio`) and
  rounded once at the cent, half up; recipient lines are earned less attributed so both sum to the total.

## In the projection

- Direct accounts (`household.projector.Funders`, `SpousalLoanBook`, `HouseholdIncome.attributed`): tracks per-owner,
  per-funder unit shares (`Funder(personId, loanId)` keeping direct spousal prescribed-rate loans distinct from gifts
  and carrying the owner's s. 47(1)(b) pooled ACB on dispositions) and splits income across attribution boundaries
  (deaths, non-residence, unions, separations, divorces; common-law ends on separation since plan separations last 90+
  days). Calls the calculator once per non-owner funder (with `DirectLoan` on `Earned` for a spousal loan) with the full
  holding so every part (including the owner's own) is read from `partsOfTheHolding`. Each active `spousalLoans` entry
  settles simple daily interest on December 31 (within s. 74.5(2)(b)'s 30 days), permanently disqualifies later years
  under ss. 74.5(2)(b) and (c) if `interestPaid` is false, a year is listed in `missedInterestYears`, or December 31
  settlement falls short (`SPOUSAL_LOAN_INTEREST_UNPAID`), includes paid interest in the lender's income under s.
  12(1)(c), and passes the s. 20(1)(c)(i)-eligible portion of paid interest (scaled by borrowed principal still used in
  income-earning taxable property) through the calculator so it stays on the borrower when s. 74.5(2) holds and
  attributes back to the lender inside an attribution period when disqualified or tainted. Deemed dispositions at death
  not rolled over to a surviving spouse fall within the final attribution period. For dependant-owned `CHEQUING`,
  `SAVINGS`, and `NON_REGISTERED` in-trust accounts funded by parents, `HouseholdIncome` routes income pieces through
  the calculator with `SpousalAttributionRequests.ofMinor` (ITA s. 74.1(2), attributing income until the calendar year
  the dependant attains 18 while leaving disposition capital gains and second-generation reinvested income on the
  dependant's return) or `SpousalAttributionRequests.ofRevocable` when `revocable` is true (s. 75(2), attributing both
  income and capital gains during the funder's lifetime while resident in Canada, even past 18). `CHILD_BENEFITS`
  transfers credit the child as funder (exempt under s. 122.61).
- Trusts (`ContributionTerms`, `TrustAttributions`, `ContributedProperty`, `TrustInvestments`; docs/model/trusts.md):
  classifies each gift, loan, and transferred account once per run for ss. 75(2), 74.3, and 56(4.1), then queries the
  calculator per year/round for s. 75(2) income and capital-gain attribution (feeding `holdingShareReached` into T3
  computations), s. 74.3(1) spousal and minor-child (s. 74.1(2)) payouts and designated gains, and s. 56(4.1)
  `creditorsIncome` (keyed by payer corporation or investments, measured at actual dividend amounts net of loan
  interest). Account transfers to a trust preserve spousal attribution through the trust under ss. 74.5(9), 74.3(1), and
  74.2(1), honouring s. 74.5(2)'s exemption where the transferred account was funded by a qualifying spousal loan.

## Verification

- Meets docs/model/README.md, How each calculator is verified (`coverage + PIT`, outside-in audited, caller-wired).
- Published examples (`SpousalAttributionPublishedExamplesTest`, `src/test/resources/published/spousal-attribution/`):
  IT-511R ¶14 (s. 74.3(1)(a) and (b) on bonds gifted to a family trust). IT-511R ¶27 (pre-1988 substituted property) and
  IT-510 ¶11 (minor child s. 74.1(2)) are outside scope.
- Unit suite (`SpousalAttributionCalculatorTest`, `SpousalAttributionRulesAndValidationTest`) covers 95.8% of branches
  across the calculation and validation classes (enforced by `tools/check.sh`) and 95% of PIT mutations (100% line
  coverage on mutated classes), allowing the old `SpousalAttributionModel` differential specification to be retired;
  projection wiring is covered by `projections/accounts/spousal-attribution-*`.
- Its worked cases are the unit suite's and the published example's (no hand-checked scenario); validator refusals are
  tested in `SpousalAttributionRulesAndValidationTest`, and the endpoint keeps a wire-contract snapshot (a holding
  through a trust, which gives each part of the holding) and one `invalid-*` scenario for the 400 error-response shape.
