Checked by hand from ITA ss. 70(5), 84.1, 88(1), 84(2), 40(3.4)(b), 40(3.61), and 164(6) and the 2026 personal tables
(`tax/personal/2026/{federal,on}.json`, including Ontario's 2027 non-eligible dividend credit change) before running:

- Alex (`p1`, born `1946-01-01`, `lifeExpectancy: 80`, no income streams) dies `2026-12-31` owning `$20,000` personal
  chequing (`PRIMARY_WILL`) and all of OpCo (`cash: $200,000`, `PUC: $100`, `ACB: $100`);
  `corporationsWoundUpDaysAfterLastDeath: 180` closes OpCo and NewCo on `2027-06-29` (`distributedOnWindingUp: false`,
  `outlaysAndExpenses: $2,000`, default `pipelineNote: MOST_TO_ESTATE`).
- **Death (`s. 70(5)`) & Hard cost (`s. 84.1`)**: `valueAtDeath = $200,000`, `capitalGain = $199,900`,
  `hardCost = $200,000`, `shares = $200,000 − $2,000 = $198,000`.
- **`MOST_TO_ESTATE` optimal split (`note = $149,111.10`)**: instead of taking the full `$200,000` note (which leaves
  `$197,900` on the final return for `$21,003.79` tax), cutting `note` to `$149,111.10` pays a `$50,888.90` non-eligible
  dividend in the estate's 2027 GRE T3 (`15%` gross-up `$7,633.34` -> `$58,522.24` taxable income, right under the
  `$58,523` top of the 14% federal bracket) and carries back the `$50,888.90` NewCo share loss plus `$2,000` sale
  `outlaysAndExpenses` (`$52,888.90` total under `s. 164(6)(c)`), leaving `finalReturnCapitalGain = $147,011.10`
  (`taxableCapitalGain = $73,505.55`).
- **Taxes and estate**:
  - Final return (2026, age 80, taxable income `$73,505.55`, federal age credit `$5,146.97`, Ontario age credit
    `$2,397.67`): federal `$11,264.64 − $3,023.86 = $8,240.78`; Ontario `$4,516.23 − $777.03 = $3,739.20`, health
    premium `$750` = `$4,489.20`; `sharesFinalReturnTax = $12,729.98`.
  - Estate GRE T3 (2027, 0% inflation -> 2026 brackets and Ontario's 2027 `15.2283%` non-eligible dividend credit rate):
    federal `$8,193.11 − $5,284.62 = $2,908.49`; Ontario `$3,145.26 − $1,162.43 = $1,982.83`;
    `sharesEstateTax = $4,891.31`.
  - Total `taxOnShares = $17,621.29` (saving `$3,382.50`),
    `afterTaxEstate = $20,000 + $198,000 − $17,621.29 = $200,378.71` (`toHeirs = $200,378.71`, `$0` probate on `$20,000`
    `PRIMARY_WILL` cash).
