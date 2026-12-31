Checked by hand against ITA s. 129(4), s. 129(6), s. 84(2), and closing settlement rules:

- HoldCo lends `$80,000` to OpCo on 2026-01-01 at 5% with `interestDeductible: false`; OpCo opens with `$100,000` cash
  and `$100` PUC and closes on 2026-06-30 (`181` days into 2026).
- On 2026-06-30, accrued interest = `$80,000 × 0.05 × 181 / 365 = $1,983.56`. OpCo settles principal and interest in
  full before its wind-up (`$81,983.56` cash paid to HoldCo; loan `closingBalance = $0`), then distributes the remaining
  `$18,016.44` to Alex as `$100` return of PUC and `$17,916.44` non-eligible winding-up dividend (s. 84(2)).
- Because `interestDeductible` is `false`, s. 129(6) does not apply: HoldCo includes `$1,983.56` as passive interest
  income (`aggregateInvestmentIncome = $1,984`, `incomeEligible = $0`; `$768` federal including `$212` refundable Part I
  tax + `$228` Ontario = `$996` total tax, net assets `$80,987.56`).
- In 2027 and 2028, `interCorporateLoans` is omitted because the loan closed in 2026; HoldCo pays its `$996` 2026 tax
  and carries `$80,987.56` cash and net assets.
