# TFSA

## Scope

- Not covered: docs/model/README.md, Scope (the TFSA's taxes a household's plan never has, a successor holder's deemed
  contribution among them).

## Sources

- Income Tax Act ss. 146.2 (the arrangement), 207.01 ("TFSA dollar limit", "unused TFSA contribution room", "excess TFSA
  amount", "qualifying transfer"), 207.02 (the tax on an excess) to 207.07 (stored in src/test/resources/law/).
- The RC243 return and its Schedule A (stored as text in src/test/resources/forms/).
- The dollar limits by year: `registered/tfsa.json`.

## How it works

- The TFSA calculator (`personal.registered.TfsaCalculator`, `/api/v1/personal/registered/tfsa`, the
  `personal-registered-tfsa` tool, TFSA calculator page) works out one person's year as the RC243 return and its
  Schedule A do, and the projection books its figures (`TfsaRoomBook`).
- Room accrues from the year a person turns 18 (`TfsaLimits.minimumAge`), each year's TFSA dollar limit (s. 207.01(1)):
  the published years' from the reference file, later years' the latest indexed by the plan's inflation and rounded to
  the nearest $500.
- The unused room carries forward; a year's withdrawals come back as room the next January 1, in full, which nets to the
  same room as CRA's qualifying-portion rule (scenario tfsa-over-contribution). A transfer between one person's TFSAs is
  a qualifying transfer (s. 207.01(1)), using no room and giving none back.
- Deposits stop at the room, so an excess comes only from a negative opening room. It is taxed at 1% a month on the
  month's highest excess (s. 207.02; RC243 Schedule A), from the projection's first month, while the person is alive; a
  withdrawal reduces it from its month, and it lasts until withdrawals or the next January's room clear it.
- The year's tax is RC243 Part A's: the months' highest excesses totalled (Schedule A line 13) times the 1%, rounded
  once to the cent, half up (Section 2's line A and total tax payable, its other taxes out of scope); each month's tax
  shown is its own at the cent, so the months' may differ from it by a cent.

## Readings

- "Unused TFSA contribution room" at a year's end, after 2008, is A + B + C − D, "positive or negative" (s. 207.01(1)):
  A last year's unused room; B last year's distributions other than a qualifying transfer or a specified distribution; C
  the dollar limit "if at any time in the calendar year the individual is 18 years of age or older and resident in
  Canada"; D the year's contributions other than a qualifying transfer or an exempt contribution. Paragraph (a.1): the
  Minister's amount where s. 207.06 relief was given.
- The "excess TFSA amount" "at a particular time" is A − B − C − D − E: A the year's contributions at or before it (no
  qualifying transfers or exempt contributions); B and C as the room's A and B; D the dollar limit "if, at any time in
  the calendar year, the individual is resident in Canada" (no age test); E the "qualifying portion" of each
  distribution at or before it, "the lesser of (i) the amount of the distribution, and (ii) the [excess] at the time of
  the distribution if the amount of the distribution were nil". s. 207.02: 1% "of the highest such amount in that
  month".
- The excess's D allows the year's dollar limit to anyone resident in Canada at any time in the year, at any age: its
  words ask residence alone, where the room's C asks "18 years of age or older and resident". An oddity of the text: a
  minor's contributions are measured against a dollar limit that never becomes room. Implemented as written (the
  excess's `excessLimit` takes residence alone).
- The tax on an excess runs to the month of the holder's death and stops after it: s. 207.02 taxes a month "If, at any
  time in a calendar month, an individual has an excess TFSA amount", which the holder has in the month of death and no
  one has after it, and Part XI.01 has no rule continuing the individual in the estate like s. 204.91(4)'s for an RESP
  subscriber ("the subscriber's estate is deemed to be the same person as, and a continuation of, the subscriber for
  each month that ends after the death"). Settled by two independent readers. Not taken: the estate taxed on the months
  after the death. No contribution or distribution of the holder's may be dated after `dateOfDeath` (ss. 146.2(1),
  (2)(c)).
- A qualifying transfer is a direct transfer to another TFSA of the holder's, or to a spouse's or former spouse's under
  a decree, order, judgment or written separation agreement while living separate and apart. A specified distribution is
  the part of a distribution that's an advantage, specified non-qualified investment income, Part I-taxed trust income,
  a s. 207.06(1)(b)(ii) amount, or prescribed.

## Conventions

- A day's contributions come before its distributions; within each, the request's order (Schedule A: a separate line for
  each transaction, in chronological order).
- The dollar limit is room (the room's C) from the calendar year the holder turns 18, by the birth year; residence at
  any time in the year is the request's `residentInCanada`, a single fact for the year: the request doesn't give
  residence by date (the room's and the excess's tests ask only "at any time in the calendar year", which the flag
  answers).

## Rounding

- Amounts are unrounded and written to the cent, half up (docs/api.md, Values); the dollar limit past its published
  years is rounded to the nearest $500, half to the higher (s. 207.01(1)).

## Indexing and years

- Past the published years, the dollar limit is the latest indexed by the plan's inflation and rounded to the nearest
  $500 (s. 207.01(1)).
- Read: from the amount before rounding: "$5,000 adjusted for each year after 2009 in the manner set out in section
  117.1" (s. 207.01(1) (d)), whose (1)(a) takes the preceding year's "but for subsection (3)", then rounded to $500.
  registered/tfsa.json gives 2027's unrounded amount (`indexedLimit`, $7,371.72, CRA's own figure on its limits page;
  the federal factors from the stored CPI give $7,371.725), so the chain is the Act's.

## In the projection

- `TfsaRoomBook` keeps each person's room and excess year to year (`RoomBook`, shared with FHSA and RRSP room) and asks
  the calculator for the year's dollar limit (from 18, while resident in Canada at any time in the year: no
  `CEASED_TO_RESIDE` period covering the year) and the excess's tax: the year's deposits on January 1 (they stop at the
  room, so an excess is the opening's), each month's withdrawals on its first day (the month charged before they reduce
  it), months before the plan's start left out. The plan's first year takes its opening room as January 1's, the year's
  limit and last year's withdrawals already in it (so withdrawals before a mid-year start are never restored: a
  convention). Every withdrawal is an ordinary distribution and no date of death is given: a plan has no qualifying
  transfers or specified distributions, and its deaths are on December 31. In non-last years, `YearRoom.settleExcessTax`
  defers the Part XI.01 excess tax to next year's `TaxPaymentSchedule` on June 30 of the following calendar year (ITA s.
  207.07(1), adjusted past holidays under Interpretation Act s. 26), settling on December 31 only in the plan's last
  year.

## Verification

- Verified against CRA's published examples (`src/test/resources/published/tfsa/`, `TfsaPublishedExamplesTest`: RC243
  Schedule A's Kayla and CRA's Rosanna, Jamal, and Francine; Francine's 2024 is marked `otherYear` because its $7,500
  excess takes 2023's $6,500 limit where 2024's is $7,000 and its summary's "$1,500 in 2025" is a slip against its
  working $500) and pure-JUnit branch/boundary/indexing/validation tests (`TfsaCalculatorTest`), all verified with
  JaCoCo 100% branch coverage and PIT mutation testing, and outside-in form-line and statute manifests
  (`tools/citations/manifests/`). The endpoint keeps one `invalid-*` scenario for the 400 error-response shape.
  Exclusions live in `src/main/resources/scope/personal-registered-tfsa.json`.
