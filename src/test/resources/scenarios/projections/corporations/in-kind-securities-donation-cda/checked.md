Checked by hand (2026-12-03), a CCPC's in-kind gift of qualifying publicly traded securities (`Expense.inKind`, ITA ss.
38(a.1), 83(2), 89(1), 110.1(1)(a), read in `src/test/resources/law/`).

Start `2027-01-01`. Alex (`p1`, ON, born `1966-01-01`, retired `2027-01-01`, dies `2028-12-31` at age 62). OpCo earns
`$100,000` active business income a year, holds `opco-chequing` `$100,000` and `opco-investments` `$100,000` (`$20,000`
ACB). Opening CDA `$0`; no returns or inflation.

- **2027**:
  - `2027-06-01`: `corp-in-kind-gift` donates `$50,000` in-kind from `opco-investments`: `opco-investments` closes at
    `$50,000` (`$10,000` ACB, `withdrawals: $50,000`, `realizedGain: $0`, `portfolioGrowth: $0`, `sales: $0`), and
    `opco-chequing` pays nothing for the donation.
  - The `$40,000` capital gain (`$50,000 − $10,000`) qualifies under s. 38(a.1): Schedule 6 places `$40,000` in Part 4
    and line 890 and deducts it on line 895 (`taxableCapitalGains = $0`), yielding `$0` AII, `$0` AAII, and `$0`
    NERDTOH, while adding `100%` (`$40,000`) to the CDA on `2027-06-01` (`s. 89(1)` "capital dividend account"
    `(a)(i)`). Schedule 2 deducts all `$50,000` against `$100,000` net income (under the `75% = $75,000` limit,
    `s. 110.1(1)(a)`), leaving `$50,000` taxable income.
  - Corporate tax on `$50,000` ABI (`tax/corporate/2026/{federal,on}.json` at 2027 rates): federal `9%` = `$4,500`,
    Ontario `2.2%` = `$5,750 − $4,650 = $1,100`, net tax `$5,600` (due `2028-02-29`).
  - `2027-09-01`: OpCo pays a `$40,000` `CAPITAL` dividend to Alex. `cdaBeforeDividends` reflects the June 1 `$40,000`
    addition immediately, so the entire `$40,000` is within CDA (`s. 83(2)(a)`): `partIIITax = $0`, `cda.closing = $0`,
    Alex's personal tax `$0`, `opco-chequing` closes at `$100,000 + $100,000 − $40,000 = $160,000`,
    `netAssets = $204,400`.
- **2028**: OpCo earns `$100,000` ABI (`netTax = $11,200`), pays 2027's `$5,600` balance + `$3,375` quarterly
  instalments (`$8,975`), closing cash `$251,025`, portfolio `$50,000`, `netAssets = $293,200`. Alex dies `2028-12-31`:
  secondary will shares `$289,300` (`sharesEstateTax = $89,194.57` under `LOSS_CARRY_BACK`), primary will `$40,411.50`
  (`$40,000` dividend + `$411.50` sales tax credits), after-tax estate `$240,516.93`.
