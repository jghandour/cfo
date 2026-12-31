Checked by hand: a household's in-kind gift of qualifying publicly traded securities (`Expense.inKind`, ITA ss. 38(a.1),
118.1, 127.52(1)(d.1)).

Start `2026-01-01`. Alex (`p1`, ON, born `1966-01-01`, retires `2028-01-01`, dies `2028-12-31` at age 62). Opening:
`chequing` `$0`, `sale-investments` `$300,000` (`$0` ACB), `gift-investments` `$100,000` (`$0` ACB). No returns or
inflation.

- **2026**:
  - `2026-01-15`: `sell-for-cash` transfers `$300,000` from `sale-investments` to `chequing`, realizing `$300,000`
    regular capital gain (`sharesGainOrLoss = $300,000`, `taxableCapitalGains = $150,000`,
    `netIncome = taxableIncome = $150,000`).
  - `2026-06-01`: `charity-in-kind` donates `$100,000` in-kind from `gift-investments`: `gift-investments` closes at
    `$0` and `chequing` stays at `$300,000`. Under s. 38(a.1), the `$100,000` capital gain carries `0%` regular
    inclusion (`taxableCapitalGains` remains `$150,000`), while full `$100,000` FMV enters the donation pool (under the
    `75% × $150,000 = $112,500` limit).
  - Regular federal tax on `$150,000` (`tax/personal/2026/federal.json`):
    `$8,193.22 + $11,997.01 + $8,568.30 = $28,758.53`, less BPA `$16,452 × 14% = $2,303.28` = `$26,455.25`. Claiming
    `$91,328.44` of donations (`$200 × 14% + $91,128.44 × 29% = $28.00 + $26,427.25 = $26,455.25`) brings regular
    federal tax to `$0`, carrying `$8,671.56` forward to 2027.
  - Form T691 minimum tax (s. 127.52(1)(d.1)): `adjustedTaxableIncome` = `$150,000` taxable income `+ $150,000`
    non-taxable half of the regular capital gain `+ $30,000` (`30%` of the `$100,000` gifted securities capital gain) =
    `$330,000`. Less `$181,440` exemption = `$148,560 × 20.5% = $30,454.80`, less `50% × $2,303.28 = $1,151.64` and
    `80% × $26,455.25 = $21,164.20` = `$8,138.96` federal AMT (`netFederalTax = $8,138.96`).
  - Ontario (`tax/personal/2026/on.json`): tax on `$150,000` is `$12,363.99`, less BPA `$655.94` and donations
    `$10,180.03` = `$1,528.02` (`$0` surtax), plus Ontario AMT `$8,138.96 × (5.05 / 20.5) = $2,004.96`
    (`tax = $3,532.98`), plus `$750` health premium = `$4,282.98`. Total 2026 personal tax `$12,421.94`, net worth
    `$300,000 − $12,421.94 = $287,578.06`.
