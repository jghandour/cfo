Checked by hand (2026-11-01), two running costs on the same days funded by one sale (the trace).

HoldCo holds an empty chequing account (its cash-flow account) and a $100,000 fund costing $50,000, nothing growing. It
pays $1,200 a year of investment management (deductible from its investment income) and $600 of club dues
(non-deductible), each accrued at the month ends by days. Alex dies at the end of 2026.

- January 31: $1,200 × 31/365 = $101.92 and $600 × 31/365 = $50.96. With no cash, one sale of $152.88 pays both (a
  $76.44 gain, half the fund's cost), then each is paid from chequing; each month after the same, by its days.
- The year: $1,800 of costs and of sales, a $900 gain; the fund closes at $98,200, its cost $49,100.
- The return: $450 of taxable capital gains less the $1,200 deduction, a $750 non-capital loss carried forward; the
  untaxed $450 adds to the CDA. No tax.

Not checked by hand: Alex's shares at his death.

Re-checked 2026-11-11, from the Act, before re-recording: the way out of Alex's shares (HoldCo) at the death is now the
strategy's, the most to the heirs (`SharesAtDeathCalculator.Strategy`, docs/model/shares-at-death.md), no longer the
least tax. Alex's shares are worth $93,412.75 at death (s. 70(5): the wind-up's payout), all gain over a nil cost. The
pipeline, still the least tax ($6,388.34 on the final return), pays no taxable dividend, so the refund its dividends
would bring stays in the corporation (s. 129(1)(a)), $7,528.67: the heirs get $93,412.75 − $7,528.67 − $6,388.34 =
$79,495.74. The wind-up pays the estate $93,412.75: $25,000 of capital dividends (its CDA, s. 83(2): not income),
$68,412.75 non-eligible, all but the paid-up capital (nil on Alex's shares) a dividend (s. 84(2)), and its taxable
dividends bring the whole refund. The loss carry-back: the estate's loss on the shares, their cost $93,412.75 (their
value at death, s. 70(5)(b)) less their proceeds, the paid-up capital (s. 54 "proceeds of disposition" (j) leaves the s.
84(2) dividend out), nil: $93,412.75. The stop-loss rule (s. 112(3.2)(a)): the lesser of the capital dividends, $25,000,
and the loss less the taxable dividends, $25,000, is under half the lesser of the loss and the gain, $46,706.38: nil.
Carried back to the final return (s. 164(6), the estate's first taxation year), it takes the $93,412.75 gain to nil, and
Alex has no other tax that year: the final return's tax on the shares is nil. The estate, a graduated rate estate in its
first taxation year, which ends in 2027 (the wind-up is the day after the December 31, 2026, death), is taxed on the
dividends grossed up (s. 82(1)(b): 15% of the non-eligible, $10,261.91), $78,674.66 taxable: federal $12,324.31 on the
brackets (s. 117(2), unindexed at no inflation; no minimum tax, s. 127.55(f)(i)) less the dividend tax credit (s. 121:
9/13 of the non-eligible), $7,104.40: $5,219.91; Ontario $4,989.20 (under the surtax) less its dividend tax credit
(15.2283% of the non-eligible (s. 19.1(a.4): a year ending after 2026)), $1,562.71: $3,426.49 (Taxation Act, 2007);
$8,646.40 in all, as the engine has it. The heirs get $93,412.75 − $8,646.40 = $84,766.35, $5,270.61 more than the
pipeline. The 50% solution is the same (its capital dividends already within its limit) and the double tax adds the
final return's $6,388.34, so the loss carry-back, the first in order of the two. What moved: `sharesWay` LOSS_CARRY_BACK
(was PIPELINE); `shares` and `secondaryWill` $93,412.75 (were $85,884.08); `sharesEstateTax` and `taxOnShares` $8,646.40
(were nil and $6,388.34); `sharesFinalReturnTax` and the 2026 `taxOwing` nil (were $6,388.34), Alex's 2026 return nil
throughout (the gain less the loss carried back, `sharesGainOrLoss` nil); `afterTaxEstate` $84,766.35 (was $79,495.74)
and `toHeirs` $84,766.35 (was $79,495.74), both up $5,270.61, the heirs' gain above; the totals with them. Nothing else
moved.

Re-checked 2026-11-15, from the Act, before re-recording: the wind-up the day after the death opens with HoldCo's 2026
return's next opening (`CorporateYear.nextOpening`), so its $750 non-capital loss carried forward comes off the
wind-up's taxable income (s. 111(1)(a); the estate's acquisition of the shares isn't an acquisition of control, s.
256(7)(a)(i)(C), so s. 111(5) doesn't apply). The wind-up's Part I tax on investment income (38.67% federal after the
refundable tax, 11.5% Ontario) falls by $750 × 50.17% = $376.27 and its non-eligible RDTOH addition (s. 129(4), 30.67%)
by $230.02, so the payout grows by $750 × 19.5% = $146.25, all a non-eligible dividend (s. 84(2)): Alex's shares are
worth $93,559 at death (were $93,412.75). The final return's tax on the shares stays nil (the loss carried back still
takes the gain to nil). The estate's dividends gross up by $168.19 (15%, s. 82(1)(b)), taxed at 20.5% federal less 9/13
of the gross-up ($34.48 − $15.19) and 9.15% Ontario less 15.2283% of it ($15.39 − $3.34): $31.34 more, $8,677.74. What
moved: `shares`, `secondaryWill` and `sharesGain` $93,559; `sharesEstateTax` and `taxOnShares` $8,677.74 (the year's and
the totals' with them); `afterTaxEstate` and `toHeirs` $84,881.26 (+$114.91, the $146.25 less the $31.34). Nothing else
moved.

2026-11-23, Schedule 6 by part (the corporate tax design's A1, in the history: the projection gives the T2 capital
property's parts, each row in dollars, half up, and line 890 is their total): the twelve monthly sales are Part 1 rows
($899.99 at the cent, the rows $897 as written), so line 890 is $897 (was $900, the total rounded once), R $448.50
written $449 on line 113 (was $450): the non-capital loss $751 (was $750), the wind-up's opening loss with it, Alex's
shares $93,558 (were $93,559) and their estate tax $8,677.52 (was $8,677.73), `toHeirs` $84,880.48. The CDA still takes
the exact gain's half. Nothing else moved but the parts' placement (Part 1, not Part 4).
