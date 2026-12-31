# FHSA

## Scope

- Not covered: docs/model/README.md, Scope (the FHSA's taxes a household's plan never has, a successor holder's deemed
  contribution among them).

## Sources

- Income Tax Act ss. 146.6 (the arrangement, annual FHSA limit, FHSA carryforward, maximum participation period, FHSA
  deduction, withdrawals, transfers, successor holder and cessation), 207.01(1) ("designated amount", "excess FHSA
  amount"), 207.021 (1% monthly tax on excess FHSA amount), 207.022 and 207.07 (stored in src/test/resources/law/).
- T1 Schedule 15 (5000-S15 E (25)), T4FHSA (25), RC728 E (25) and RC728-SCH-A E (25) (stored as text in
  src/test/resources/forms/).
- The statutory limits and rules: `registered/fhsa.json`.

## How it works

- The FHSA calculator (`personal.registered.FhsaCalculator`, `/api/v1/personal/registered/fhsa`, the
  `personal-registered-fhsa` tool) works out one person's year across T1 Schedule 15, T4FHSA and RC728 with its Schedule
  A.
- Limits are fixed in the Act and not indexed: $8,000 annual room, $8,000 maximum carryforward, $40,000 lifetime limit.
  Room accrues only once an FHSA is opened (`firstOpenedYear`, 2023 or later) and stops after the maximum participation
  period: the end of the year following the earliest of the 14th anniversary of first opening (+15 years), attaining age
  70 (end of the year turning 71), or the first qualifying withdrawal.
- Contributions made after the first qualifying withdrawal are not deductible (Schedule 15 line 68940). Direct transfers
  from an RRSP (s. 146(16)(a.2)) consume FHSA room and the $40,000 lifetime limit without creating a new FHSA deduction.
- Taxable withdrawals (s. 146.6(6), T4FHSA box 22) bear lump-sum withholding under ITR s. 103(4) (`LumpSumWithholding`,
  T4FHSA box 30). Qualifying withdrawals (box 20), designated amounts (boxes 36 and 38) and direct transfers to an RRSP
  or RRIF (s. 146.6(7)) bear none.
- Participation room is, within the maximum participation period, the annual limit plus the carryforward, at most what
  the $40,000 lifetime limit leaves, plus unused re-participation room, less last year's end excess. The month's highest
  excess starts from the excess carried into the month and rises with contributions and RRSP transfers in; taxable and
  cessation withdrawals reduce it, designated amounts (each at most the excess then) reduce it, and qualifying
  withdrawals and transfers to an RRSP or RRIF reduce none.
- The response carries the year's Schedule 15 lines for the first FHSA opened (68930), the designated withdrawals
  (68945, box 38), the earlier years' designated transfers (68950) and the year's (68955, box 36). Its `next` figures
  are the lines the next year's calculation starts from: `nextAnnualLimitCarryoverB` its line 4, `nextFhsaCarryforward`
  its line 15, Schedule A's `nextParticipationRoomCarryforward` and `nextUnusedReParticipationRoom` its Section 1 lines
  41 and 13, `nextLifetimeUsed` its variable G of s. 207.01(1) "excess FHSA amount" D(ii). Schedule A's
  `unusedParticipationRoom` is Section 2 column G at the year's end, floored at nil where the form lets it go negative:
  column D carries a negative G on as nil (instruction 7), so the next transaction starts from the same figure.
- Monthly excess tax (s. 207.021; RC728 Schedule A): 1% of each month's highest excess FHSA amount while alive, rounded
  to the cent half up per month; RC728 Part A line 1 (Schedule A Section 3 line 13) is the sum of the 12 monthly taxes.

## Readings

- **The annual limit's (b) is floored as a whole, not its bracket**: s. 146.6(1) "annual FHSA limit" (b) is "the amount
  determined by the formula $8,000 + D − (E − F)", and s. 257 deems nil only "an amount ... required under this Act to
  be determined ... by ... an algebraic formula": (b)'s result. The bracket (E − F) is a term inside it, not floored on
  its own: where the drafters wanted a term floored they made it a formula of its own ("the amount determined by the
  formula G − H" inside F) or wrote "the amount by which ... exceeds" (E, the net RRSP-to-FHSA transfer amount, is such,
  never below nil). So where E is below F, the difference adds to $8,000 + D. E falls below F where contributions make
  an excess FHSA amount and the holder designates it out as a paragraph (a) transfer (opened in 2025 with $5,000 from an
  RRSP: 2025's (b) $3,000, the 2026 carryforward $3,000; 2026, $14,000 contributed and $3,000 designated under (a): E
  $2,000, F $5,000, (b) $14,000). Schedule 15's line 36 ("Line 24 minus line 35") has no floor either; the engine's
  `partB` is line 39. Settled by two independent readers. Not taken: the bracket floored at nil ($11,000 in the
  example). An oddity of the text: the holder's limit passes $8,000 plus the carryforward by what was designated out,
  and the unfloored bracket can recur in later years, bounded by paragraph (a) (the year's contributions), the
  carryforward's $8,000 cap and s. 146.6(5)(b)'s $40,000.

- **Designations within the Act's caps**: s. 207.01(1) "designated amount" is "an amount, not exceeding the excess FHSA
  amount of the individual", its paragraph (a) a transfer "to the extent that it does not exceed the total of all
  amounts transferred under paragraph 146(16)(a.2) ... on or before the date of the designation less the total of all
  amounts previously designated under this paragraph", and its paragraph (b) a withdrawal "to the extent that it does
  not exceed the total of all amounts contributed ... on or before the date of the designation less the total of all
  amounts previously designated under this paragraph". A request whose designation passes a cap is refused on its field,
  not cut down. The earlier years' figures are the request's constraints: `priorDesignatedTransfersOut` (line 20) and
  `priorRrspTransferOffsetF` (line 34, F: a sum of each year's lesser of its net transfers less F and a cap, so never
  past the transfers in) each at most `priorRrspTransfersIn` (line 17), and `priorDesignatedWithdrawals` (the earlier
  years' T4FHSA box 38) at most `priorContributions` (their box 18) where that is given. The year's designations are the
  calculator's, in one walk by date (a day's contributions and transfers in before its designations, those in the
  request's order), each held first to its paragraph's cap and, where that doesn't refuse it, to the excess on its day:
  a `DESIGNATED_TRANSFER` within the transfers in to its day (line 17 and the year's) less line 20 and the year's
  accepted designated transfers, a `DESIGNATED_WITHDRAWAL` within the contributions to its day (`priorContributions` and
  the year's) less `priorDesignatedWithdrawals` and the year's accepted designated withdrawals. A refused designation is
  none made (docs/testing.md, Reference models: refusals, a total held to a limit counts only the claims no other rule
  refuses): it counts in no cap, and the excess after it is as if it weren't made. Line 20 and the prior designated
  withdrawals, the earlier years' designations as filed, are taken as given even where refused, the room past them nil,
  not negative. Paragraph (b) reads "contributed": the RRSP transfers in (box 32, 34) are not contributions (box 18),
  and paragraph (a) bounds the transfers designated. Where `priorContributions` is left out, paragraph (b) isn't
  bounded, except in the first year opened, when there were none (a convention: no line of Schedule 15 or the
  participation room statement gives the contributions to date; lines 44 and 52 give only a lower bound, which would
  refuse lawful designations). Not taken: a refused designation counted as made, or as made up to its cap, which would
  refuse a lawful designation after it ($10,000 transferred in, an excess of $2,000: $9,000 designated, then $2,000 the
  next day: only the first is refused).

- **The refusals gathered**: where the constraints refuse only these earlier years' figures (no shape error, which
  validation refuses alone), the normalizer asks the calculator too and the response names R0 ∪ R1 (docs/testing.md,
  Reference models): R0, the constraints' refusals and the walk's on the request as given; R1, the same with every field
  R0 names read as not given (a refused line 20, F or prior box 38 at its absent default, nil; a refused designation
  nil), a field both name kept as R0 gives it. So a refused line 20 doesn't hide a designation's refusal
  (`FhsaCalculatorTest`). Each figure R1 reads as nil only widens the walk (more room under (a) or (b); line 20 nil
  raises the lifetime used where `priorLifetimeUsed` isn't given, so lowers the room and raises the excess a designation
  may take), and a designation R0 refuses already counts as none, so R1 names nothing R0 doesn't for these rules; it is
  worked all the same, the set as defined. Not taken: R1 with the earlier years' figures alone read as nil and R0's
  refused designations kept, which can refuse a later designation for the excess a designation R0 itself refused would
  take (`FhsaCalculatorTest`: $135.93 refused under (b), then $2,000 within the $2,000 excess; kept, the $135.93 would
  leave $1,864.07 and refuse the $2,000).

- The tax on an excess runs to the month of the holder's death and stops after it: s. 207.021 taxes a month "If, at any
  time in a calendar month, an individual has an excess FHSA amount", which the holder has in the month of death and no
  one has after it, and Part XI.01 has no rule continuing the individual in the estate like s. 204.91(4)'s for an RESP
  subscriber. Settled by two independent readers. Not taken: the estate taxed on the months after the death. No
  contribution, transfer or withdrawal of the holder's may be dated after `dateOfDeath` (ss. 146.6(1), (2)(c); RC728
  Schedule A Section 2 Instruction 12).

## Conventions

- A day's contributions and RRSP transfers in come before its withdrawals and designated amounts; within each, the
  request's order.
- When `deductionClaimed` is omitted, the calculator claims the full available deduction (lesser of Schedule 15 line 51
  and line 56).

## Rounding

- Amounts are written to the cent, half up (docs/model/conventions.md, A form's precision). Each month's 1% excess tax
  is rounded to the cent half up (RC728 Schedule A Section 2), and the annual excess tax is the sum of the 12 monthly
  taxes (Section 3 line 13).

## Indexing and years

- The $8,000 annual limit, $8,000 carryforward cap and $40,000 lifetime limit are fixed in s. 146.6 and not indexed.
  FHSAs exist from 2023 onward.

## In the projection

- `FhsaRoomBook` (`RoomBook`, shared with TFSA and RRSP room) tracks each holder's participation room, annual deduction
  limit, unused contributions and excess tax year to year through `FhsaCalculator` for people who hold an FHSA or enter
  opening FHSA state.
- `FhsaMaturity` closes any FHSA reaching the end of its maximum participation period on December 31 (s. 146.6(1), (7),
  (16)): rolls the remaining balance tax-free into the holder's highest-ranked RRSP or RRIF without using RRSP room, or
  withdraws it as taxable FHSA income (T4FHSA box 26, T1 line 12905) when the holder has no RRSP or RRIF.
- A plan designates no FHSA amount (its withdrawals are qualifying, taxable or transfers to an RRSP or RRIF), so it
  gives no `priorContributions` or `priorDesignatedWithdrawals`: no cap of s. 207.01(1) "designated amount" is reached.
- In non-last years, `YearRoom.settleExcessTax` defers the Part XI.01 excess tax to next year's `TaxPaymentSchedule` on
  June 30 of the following calendar year (ITA s. 207.07(1), adjusted past holidays under Interpretation Act s. 26),
  settling on December 31 only in the plan's last year.

## Verification

- Verified against CRA's published examples (`src/test/resources/published/fhsa/`, `FhsaPublishedExamplesTest`:
  participation room, carryforward, deduction, RRSP transfer, and excess FHSA amount examples), pure-JUnit
  branch/boundary/refusal/validation tests (`FhsaCalculatorTest`, including all validator refusals), and a whole case
  worked by hand before the engine ran (`FhsaWorkedExamplesTest`: a transfer designated out of the excess adding to the
  annual limit through E − F, with the months it was taxed), all held to JaCoCo >= 95% branch coverage and PIT mutation
  testing, and outside-in form-line and statute manifests (`tools/citations/manifests/`). The endpoint keeps its
  wire-contract snapshot and one `invalid-*` scenario (`invalid-before-2023`) for the 400 error-response wire shape.
  Exclusions live in `src/main/resources/scope/personal-registered-fhsa.json`.
