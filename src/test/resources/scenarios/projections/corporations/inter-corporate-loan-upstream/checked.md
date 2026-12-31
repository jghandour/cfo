Checked by hand against ITA s. 15(2), s. 80.4(2), s. 129(6), and s. 181.2(3)-(4):

- Subsidiary OpCo (`holderId: holdco`) advances `$50,000` upstream to parent HoldCo on 2026-01-02 at `0%` interest
  (`interestDeductible: false`).
- Because the borrower is a corporation resident in Canada rather than a person or partnership, neither ITA s. 15(2) nor
  s. 80.4(2) applies (`personalTax = $0`, no shareholder loan benefit).
- At 0% interest, both OpCo and HoldCo report `$0` interest income and deduction (`interestIncluded = $0`,
  `deductiblePortion = $0`), leaving HoldCo cash `$50,000` / net assets `$0` and OpCo cash `$50,000` / net assets
  `$100,000`.
- For Schedule 33 (s. 181.2(3)-(4)), HoldCo adds the `$50,000` inter-corporate payable to `loansAndAdvances`
  (`line 108`: `additions = $50,000`, `taxableCapital = $50,000`) while OpCo claims `$50,000` `investmentAllowance`
  (`line 402`, `taxableCapital = $0`).
