Checked by hand when added (2026-11-11), worked from the law before the engine ran: the last death's CPP death benefit
on the same T3 as the shares' wind-up dividends.

shares-at-death-fifty-percent-refund's plan (Alex alone, all of HoldCo, the fund; dies at the end of 2026 at 60) with a
CPP from 65 on Service Canada's estimate ($12,000 a year), so never paid him.

- The death benefit: $5,000 (CPP Act s. 57(1.2)): Alex dies after 2024 (a), a death benefit is payable (b: from an
  estimate he's taken to have the minimum qualifying period, docs/model/cpp.md), he received no retirement pension (c),
  and with no survivor no survivor's pension is payable (d). Paid to his estate (s. 71(1)) in January 2027; no one in
  the plan outlives him, so the estate keeps it: its income (ITA s. 56(1)(a.1)), other income (T3 line 12) on its
  graduated rate estate's T3 for its first taxation year (2026-12-31 to 2027-12-30), the year the wind-up's dividends
  are paid (one return a year).
- The estate's return on the benefit alone (`estateReturn`): no personal credits, 14% federal and 5.05% Ontario (2027's
  tables, 2026's grown with no inflation): $700.00 + $252.50 = $952.50.
- The final return, HoldCo's wind-up and the ways' payouts are fifty-percent-refund's: the benefit is the estate's, not
  the final return's (s. 56(1)(a)(i)(F) leaves it out of Alex's), so the final return without the shares is $7,165.79
  (exact), the probate $750. Each way's estate tax on the shares is now the return with the benefit less the return on
  the benefit alone:
  - The 50% solution: $71,000.7305 of eligible dividends, $97,981.0080 grossed up, with the $5,000: $102,981.0080.
    Federal 14% x $58,523 + 20.5% x $44,458.0080 = $17,307.1116, less the credit 6/11 of the gross-up $14,716.5150:
    $2,590.5966. Ontario 5.05% x $53,891 + 9.15% x $49,090.0080 = $7,213.2312, under its credit (10% of the grossed-up
    amount, $9,798.10): nil. The return $2,590.5966, so the shares' part $2,590.5966 - $952.50 = $1,638.0966 (was
    $1,565.5966: the benefit's federal tax is now at 20.5%, its Ontario tax absorbed by the dividends' credit).
  - The loss carry-back: $32,432.4324 eligible, $44,756.7568 grossed up, with the $5,000: $49,756.7568. Federal 14% =
    $6,965.9460 less 6/11 of $12,324.3243, $6,722.3587: $243.5873; Ontario's under its credit. The shares' part
    $243.5873 - $952.50 = -$708.9127 (the dividends' credits take the benefit's tax). To the heirs from the shares:
    $112,432.4324 - $2,812.41 (its final-return tax) + $708.91 = $110,328.93, under the 50% solution's $127,216.9467
    - $1,638.0966 = $125,578.85. The pipeline and the double tax pay no dividends past the note to the estate, so
      nothing moves there and they stay below it (fifty-percent-refund's check). The 50% solution again.
- The estate: `sharesWay` FIFTY_PERCENT_SOLUTION, `sharesEstateTax` and `taxOnShares` $1,638.10, `cppDeathBenefit`
  $5,000, its `estateReturn` $952.50 of tax. End of plan: afterTaxEstate and toHeirs $217,735.56
  (fifty-percent-refund's)
  - $72.50 (the shares' estate tax) + $5,000 - $952.50 = $221,710.56.

The engine then ran and agreed on every figure (sharesEstateTax and taxOnShares $1,638.10, estateReturn $952.50, toHeirs
$221,710.56); engine.tables adds the CPP tables the death benefit reads and the 2027 personal tax tables.
