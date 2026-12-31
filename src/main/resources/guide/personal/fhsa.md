---
title: "FHSA"
order: 9
operations:
  - personal-registered-fhsa
  - personal-registered-fhsa-years
---

The FHSA calculator works out one person's First Home Savings Account year as T1 Schedule 15, T4FHSA, and the RC728
return with its Schedule A do: the annual FHSA limit, maximum deduction (T1 line 20805) and unused contributions carried
forward, the T4FHSA slip totals and lump-sum withholding on taxable withdrawals, and the participation room, monthly
excess FHSA amounts and {ref registered/fhsa.json:rules.overContributionTax.perMonthRate as=percent} monthly tax.

- *First opened year*: the calendar year you first opened an FHSA (or became a successor holder). Participation room
  begins only once an FHSA is opened and ends at the end of the year following the earliest of the 14th anniversary of
  opening, attaining age 70, or your first qualifying withdrawal.
- *Carryforwards and opening balances*: from your CRA FHSA participation room statement (unused carryforward up to
  {ref registered/fhsa.json:rules.maxCarryforward as=dollars}, unused contributions, prior annual limits and deductions,
  prior RRSP transfers and any prior excess); and, from your T4FHSA slips of earlier years, the total contributed (box
  18) and designated withdrawals (box 38), which bound this year's designated withdrawals.
- *Contributions, RRSP transfers and withdrawals*, each dated: contributions (T4FHSA box 18), transfers from an RRSP or
  spousal RRSP (boxes 32 and 34), qualifying withdrawals (box 20, tax-free), taxable withdrawals (box 22, subject to
  lump-sum withholding), cessation amounts (box 26), designated withdrawals and transfers (boxes 38 and 36, to eliminate
  an excess: each at most the excess on its day, a designated transfer at most the RRSP transfers in to its day not
  already designated, and a designated withdrawal at most the contributions to its day not already designated, earlier
  years' included where you give them; past any of these it is refused), and tax-free transfers to an RRSP or RRIF. A
  designated transfer out can leave the net RRSP transfers below their offset F, and the difference then adds to the
  year's annual limit (Income Tax Act s. 146.6(1), as Schedule 15's line 36 works it).
- *Deduction claimed*: the amount you elect to deduct on T1 line 20805; empty takes the full available deduction.
- *Date of death*: no excess tax for a month after it.

Not covered: the FHSA's taxes a household's plan never has.

## Fields

- `FhsaCalculator.FhsaRequest.year`: the calendar year of the FHSA's return; the current year when empty.
- `FhsaCalculator.FhsaRequest.province`: the holder's province of residence for lump-sum withholding on taxable
  withdrawals.
- `FhsaCalculator.FhsaRequest.birthDate`: the holder's birth date, which sets the age-71 end of the maximum
  participation period.
- `FhsaCalculator.FhsaRequest.firstOpenedYear`: the calendar year the holder first opened an FHSA; empty when none has
  been opened.
- `FhsaCalculator.FhsaRequest.firstQualifyingWithdrawalYear`: the calendar year of the first qualifying withdrawal, if
  made in a prior year or this year.
- `FhsaCalculator.FhsaRequest.dateOfDeath`: the holder's date of death, in the year; no excess tax for a month after it.
- `FhsaCalculator.FhsaRequest.deductionClaimed`: the FHSA deduction claimed on T1 line 20805; empty takes the full
  available deduction.
- `FhsaCalculator.FhsaRequest.Contribution.date`: the day of the contribution, in the year.
- `FhsaCalculator.FhsaRequest.Contribution.amount`: the amount contributed (T4FHSA box 18).
- `FhsaCalculator.FhsaRequest.TransferFromRrsp.date`: the day of the RRSP-to-FHSA transfer, in the year.
- `FhsaCalculator.FhsaRequest.TransferFromRrsp.amount`: the amount transferred (T4FHSA box 32 or 34).
- `FhsaCalculator.FhsaRequest.TransferFromRrsp.spousal`: true for a spousal RRSP transfer (box 34), false for own RRSP
  (box 32).
- `FhsaCalculator.FhsaRequest.Withdrawal.date`: the day of the withdrawal or transfer out, in the year.
- `FhsaCalculator.FhsaRequest.Withdrawal.amount`: the amount withdrawn or transferred out.
- `FhsaCalculator.FhsaRequest.Withdrawal.type`: qualifying (box 20), taxable (box 22), cessation (box 26), designated
  withdrawal (box 38), designated transfer (box 36), or tax-free transfer to an RRSP or RRIF.
