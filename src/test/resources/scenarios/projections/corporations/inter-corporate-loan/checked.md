Checked by hand against ITA s. 129(6), s. 125(1)(a), s. 181.2(3)-(4), and Schedule 7:

- HoldCo lends $200,000 to its associated corporation OpCo on 2026-07-01 at 5% (`interestDeductible: true`, `$50,000`
  repaid on 2027-07-01 and 2028-07-01); OpCo earns `$100,000` active business income a year.
- 2026 (`184/365` days on `$200,000`): daily interest = `$200,000 × 0.05 × 184 / 365 = $5,041.10`. OpCo deducts
  `$5,041.10` (`incomeEligible = $94,959`, total tax `$11,106`); by s. 129(6), `$5,041.10` is excluded from HoldCo's
  aggregate investment income (`$0`) and deemed active business income (`incomeEligible = $5,041`).
  `LARGEST_INCOME_FIRST` assigns 1.01% (`$5,050`) of the `$500,000` business limit to HoldCo and 98.99% (`$494,950`) to
  OpCo; HoldCo total tax = `$591` (`$454` federal, `$137` Ontario). HoldCo cash = `$55,041.10`, net assets =
  `$254,450.10`, Schedule 33 `investmentAllowance` (line 402) = `$200,000`.
- 2027 (`181/365` on `$200,000` + `184/365` on `$150,000`): daily interest = `$8,739.73`. OpCo
  `incomeEligible = $91,260` (net tax `$10,222`); HoldCo `incomeEligible = $8,740`, `aggregateInvestmentIncome = $0`,
  Schedule 23 = 1.75% (`$8,750`), total tax = `$978`, cash = `$113,189.83`, net assets = `$262,211.83`, Schedule 33
  `investmentAllowance` = `$150,000`.
- 2028 (leap year, `182/366` on `$150,000` + `184/366` on `$100,000`): daily interest = `$6,243.17`. OpCo
  `incomeEligible = $93,757` (net tax `$10,501`); HoldCo `incomeEligible = $6,243`, `aggregateInvestmentIncome = $0`,
  Schedule 23 = 1.25% (`$6,250`), total tax = `$699`, cash = `$168,455.00`, net assets = `$267,756.00`, Schedule 33
  `investmentAllowance` = `$100,000`.
