# A mixed estate freeze: redeem up to a limit, keep some shares

Checked by hand on 2026-10-24. HoldCo, $2,000,000 in cash earning nothing, frozen on 2027-01-01 at $2,000,000 (Alex the
freezor, a minor child the new shares), pays Alex's spending ($60,000 a year from 2027, growing with 2% inflation) as
non-eligible dividends until Alex dies at the end of 2029. freezePayouts: WASTING, redeemUpTo $30,000 (startDate
dollars, grown with inflation), keepFrozen $1,950,000: at most $50,000 can ever be redeemed.

- Redemptions (each payment redeems Alex's own shares within the year's room, the rest a dividend on them):
  - 2027: the limit grown a year, $30,000 × 1.02 = $30,600; paid $61,200 (the year's spending exactly): $30,600
    redeemed, $30,600 dividends. Remaining $1,969,400.
  - 2028: the room is what's left above the shares kept, $2,000,000 − $1,950,000 − $30,600 = $19,400, under the limit
    ($31,212): $19,400 redeemed of $73,913.39 paid (the spending and the 2027 tax balance). Remaining $1,950,000.
  - 2029: no room left: all $64,880.90 paid is dividends on the shares. Remaining $1,950,000.
  - The freeze (`freezes`, the years' `freeze`): redeemed 30,600, then 50,000, 50,000; remaining as above.
- The corporate attribution rule (s. 74.4(2); the child is a designated person, under 18), at the prescribed 3%
  (tax/prescribed-rates.json, Reg. 4301(c)):
  - 2027, from January 2: $2,000,000 × 3% × 364/365 = $59,835.62, less the taxable dividends on the shares, the $30,600
    paid beyond the redemption grossed up 15% (tax/personal/2026/federal.json, ITA s. 82(1)(b)): $35,190 (a redemption's
    deemed dividend, s. 84(3), isn't one): $24,645.62 deemed interest, as the response.
  - 2028: $1,969,400 × 3% = $59,082 against ($73,913.39 − $19,400) × 1.15 = $62,690.40 of dividends: none. 2029:
    $1,950,000 × 3% = $58,500 against $64,880.90 × 1.15 = $74,613.04: none.
- At Alex's death: HoldCo is worth $2,000,000 − $61,200 − $73,913.39 − $64,880.90 = $1,800,005.71 (to the cent of the
  unrounded payments, $1,800,005.72), less than Alex's $1,950,000 of preferred shares, so all of it is Alex's and the
  child's common shares get nothing; the gain over the $100 cost, $1,799,905.72.

Not checked by hand: Alex's tax each year and the final return, which other scenarios check.

2026-10-30, the amount for an eligible dependant (ITA s. 118(1)(b); Taxation Act, 2007 s. 9(4)): Alex, single, claims it
for the child, the basic personal amount less the child's income (none), indexed at 2% (to the dollar, each year's from
the last unrounded: federal $16,781 and $17,117, Ontario $11,250 and $11,475; 2029's federal is the phase-out's minimum,
$15,737, Ontario's $11,704).
- 2027: federal 14% × 16,781 = $2,349.34, Ontario 5.05% × 11,250 = $568.13 (no surtax, no reduction): $2,917.47 less tax
  ($9,102.11).
- 2028: HoldCo pays $5,834.94 less, the 2027 balance and 2028's instalments each $2,917.47 less: $68,101.53, $19,400
  redeemed, so the dividends on the shares are $48,701.53, $56,006.76 grossed up, now short of the prescribed $59,082:
  $3,075.24 of deemed interest (s. 74.4(2); was none). Taxable income $3,634.93 less (the dividends' $6,710.18, the
  interest back): federally 20.5% × 3,634.93 − 9.0301% × 6,710.18 = $139.22 and 14% × 17,117 = $2,396.38, $2,535.60
  less; Ontario 9.15% × 3,634.93 − 1.9863% × 6,710.18 = $199.31 and 5.05% × 11,475 = $579.49, $778.80 less: $3,314.40
  less ($3,943.90).
- 2029: the instalments $3,314.40 less, HoldCo pays $828.60 less ($64,053.56; $73,661.59 grossed up, past $58,500, no
  attribution), and is worth $2,000,000 − 61,200 − 68,101.53 − 64,053.56 = $1,806,644.91 at the death (the response's
  $1,806,644.92 on the unrounded payments), the gain $1,806,544.92: taxable gains $3,331.77 more, dividends $952.89
  less. Federally 33% × 2,378.88 + 9.0301% × 952.89 − 14% × 15,737 = $1,332.10 less (the response's $1,332.11), Ontario
  (13.16% × 2,378.88 − 5.05% × 11,704) × 1.56 (the surtax) + 1.9863% × 952.89 = $414.73 less: $1,746.84 less. The Canada
  child benefit from July, on 2028's income: 7% × 3,634.93 a year more, half of it $127.22.
- To the heirs 2,917.47 + 3,314.40 + 1,746.84 + 127.22 = $8,105.93 more ($1,351,615.41).

2026-11-01: Ontario's sales tax credit from July 2027 is indexed from July 2026's unrounded amounts (Taxation Act, 2007
s. 23(3.3) G: $377.61 a person, not the rounded $378), so at 2% a year a person's July 2027 amount is $385 where it was
$386, and what follows from it (cash, estates) moves by that. Figures the reference model checks
(SalesTaxCreditModelComparisonTest); no other figure moves.

Re-checked 2026-11-13, by hand: a projected year's amounts are indexed from 2026's before rounding (ITA s. 117.1(1)(a),
"but for subsection (3)"; the Taxation Act, 2007 s. 23(2) A, "if it had not been rounded to a whole dollar"; the
unrounded amounts in tax/personal/2026/federal.json and on.json), where the engine started from 2026's published,
rounded ones. At 2% a year:
- 2027: Ontario's basic personal amount is $12,988.70 × 1.02 = $13,248.47, $13,248 (was $12,989 × 1.02, $13,249), and
  the eligible dependant amount's $11,249 (was $11,250): two credit dollars less at 5.05%, Ontario tax +$0.10
  ($9,102.20). The federal amounts round as before ($16,781).
- 2028: the 2027 tax, paid in 2028 by its balance and by the instalments (half of it on September 15 and December 15),
  is $0.20 more, so HoldCo's dividend is $0.20 more ($68,104.71) and its cash $0.20 less. The dividends past the $19,400
  redeemed, ($68,104.71 − $19,400) × 1.15 = $56,010.42, against the prescribed $59,082: the deemed interest (s. 74.4(2))
  $0.23 less ($3,071.59), taxable income the same. Federal: the basic personal amount $16,451.6157 × 1.0404 =
  $17,116.26, $17,116 (was $16,452 × 1.0404, $17,117), and the eligible dependant amount with it: 2 × $0.14 = $0.28
  more, the dividend credit on $0.20 more $0.02 less: $862.81. Ontario: $13,513 and $11,474 (were $13,514 and $11,475),
  $0.10 more ($2,331.06). The year's tax $3,943.87, the refund paid April 30, 2029 $0.25 less ($5,158.33).
- 2029 (the way the response takes, the loss carry-back; docs/model/shares-at-death.md): the instalments by CRA's
  reminders are a quarter of 2027's net tax owing on March 15 and June 15 ($2,275.55 each, $0.025 more; 2028's is less
  than half of 2027's, so nothing in September and December): $4,551.10. The March one is paid partly from HoldCo's
  dividend (the year's spending is drawn on January 1, the chequing account opens empty), so the dividend is $0.025 more
  ($65,343.13); the June one is paid from the April refund. Grossed up, net and taxable income $0.03 more ($65,343.13 ×
  1.15 = $75,144.60); federal tax is nil, the unused dividend credit 9/13 × 15% × $0.025 less 20.5% × $0.029, $0.003
  less ($306.33); Ontario's +$0.002 rounds as before ($1,690.40), the final return's tax $2,440.40 as before, so its
  refund is $0.05 more ($4,551.10 − $2,440.40 = $2,110.70). HoldCo at the death is $0.20 + $0.025 less, $1,805,352.16,
  all of it Alex's frozen shares; the gain over the $100 cost, $1,805,252.16, is carried back as the estate's loss (s.
  164(6)) on the wind-up's deemed dividend of the same $1,805,252.16 (s. 84(2), the $100 of paid-up capital returned),
  no capital dividend, so no stop-loss cut (s. 112(3.2)(a)), and the final return's tax on the shares nil. The estate's
  T3 (a graduated rate estate; its year from the death ends December 30, 2030, so 2030's tables), on $2,076,040 of
  taxable non-eligible dividends: $0.23 less at the top rates, federally 15% × 1.15 × 33% less 9/13 of the gross-up,
  Ontario 1.15 × 13.16% × 1.56 (the surtax, on the tax before the dividend credit) less 15.2283% of the gross-up,
  48.89%: $0.112 less. And 2030's tables move with the indexing: the federal 33% bracket starts at $258,482.28 × 1.02⁴ =
  $279,789.53, $279,790 (was $258,482 × 1.02⁴ = $279,789.23, $279,789), a dollar more at 29% than 33%, $0.04 less;
  Ontario's 9.15% bracket at $53,891.22 × 1.02⁴ = $58,333.59, $58,334 (was $58,333.35, $58,333), a dollar more at 5.05%,
  $0.041 less, and the surtax's 56% of it, $0.023 (its thresholds round as before, $6,298 and $8,060; the other brackets
  too). Federal $469,455.55, Ontario $223,533.72 and the surtax $144,110.06: $837,099.33, $0.21 less (was $837,099.54,
  the same working on the old tables and dividend). The estate is the chequing account's $6,316.05 before the refund
  ($0.28 less: the April refund's $0.25 and June's $0.025) and the refund's $2,110.70, no probate (the shares under the
  secondary will, the rest under $50,000), and the shares' $1,805,352.16 less their tax: after tax and to the heirs
  $976,679.59 ($0.23 less, on the unrounded figures).

2026-11-15, slips at the cent: the figure that moved, net income $81,392.00 to $81,392.01: the sum of the payers' slips
at the cent is one cent more than the cent-rounded sum of the unrounded dividends. Each payer's slip is taken at the
cent as the payer reports it (HouseholdTax), so a figure that sums slips is the sum of their cents; no other figure
moved by more than a cent.

2026-11-15, the funding dividends declared at the cent (worked from the request down to the year's draws; the draws'
fractions of a cent read from the engine): each shortfall dividend is paid to the cent on its day, half up. 2028's four
draws on HoldCo: January 1 the year's spending past the chequing account, $57,069.50; May 1 the 2027 balance (April 30 a
Sunday), $5,345.20; September 15 and December 15 the instalments past what the chequing account holds, $2,348.70197 and
$3,341.30395, paid $2,348.70 and $3,341.30 (each under half a cent past the cent). The year's dividends are $68,104.70
(was their unrounded sum, $68,104.7059, shown $68,104.71): HoldCo's Schedule 3 and cash now read what Alex's T5 reports,
which moves with them, $68,104.70 (was $68,104.71), taxable 1.15 x $68,104.70 = $78,320.405, $78,320.41 (was
$78,320.42). s. 74.4(2) for 2028: $59,082 less ($68,104.70 - $19,400) x 1.15 = $56,010.405, $3,071.595 of deemed
interest, $3,071.60 (was $3,071.59); net income $78,320.41 + $3,071.60 = $81,392.01, as before, and no tax moves. 2029's
draws, January 1 $63,672.48 and March 15 $1,670.65197 paid $1,670.65, add up to $65,343.13 as before. HoldCo at the
death is $2,000,000 - $61,200 - $68,104.70 - $65,343.13 = $1,805,352.17 (was $1,805,352.16 on the unrounded payments),
all of it Alex's frozen shares, the gain over the $100 cost $1,805,252.17; the plan's withdrawals from HoldCo
$194,647.83 (was $194,647.84). The estate's tax on the shares is on $2,076,040 of taxable dividends to the dollar, as
before; the real figures move with the nominal ones.

2026-12-02, paid-up capital returned on estate-freeze redemptions (ITA ss. 84(3), 54(j), 86(2.1)(a),
docs/model/corporations.md): HoldCo's frozen preferred shares take the common shares' $100 PUC and $100 ACB.
- 2027 ($30,600 redeemed out of $2,000,000): $100 × 30,600 / 2,000,000 = $1.53 PUC returned tax-free
  (`paidUpCapitalReturned` 0 to $1.53); deemed dividend + ordinary dividend $61,198.47 (was $61,200), cutting personal
  tax by $0.33 ($9,102.20 to $9,101.87). Remaining PUC and ACB $98.47, remaining frozen value $1,969,400.
- 2028 ($19,400 remaining redemption): $98.47 × 19,400 / 1,969,400 = $0.97 PUC returned (`paidUpCapitalReturned` 0 to
  $0.97); dividends paid $68,103.06 (was $68,104.71; cash drawn $68,104.03 is $0.68 lower from 2027's $0.33 balance
  reduction and smaller instalments). Less ordinary dividends raises s. 74.4(2) deemed interest from $3,071.58 to
  $3,072.37; remaining PUC and ACB $97.50.
- 2029 and at death: HoldCo pays $65,343.04 dividends ($0.09 less) and ends with $1,805,352.93 ($0.77 higher). The
  shares at death's gain increases from $1,805,252.16 to $1,805,255.43 ($0.77 value + $2.50 ACB already applied to the
  2027–2028 redemptions); estate share tax rises $1.60 to $837,100.93 and `toHeirs` moves to $976,678.52.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $100 for the freeze's
new shares, from outside the plan (a dependant's own money), on the freeze's day, into its cash and its capital stock
(the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.secondaryWill` $1,805,352.93 to $1,805,452.93; `summary.estates[0].nominal.shares`
$1,805,352.93 to $1,805,452.93; `summary.estates[0].nominal.sharesEstateTax` $837,100.93 to $837,149.82;
`summary.estates[0].nominal.sharesGain` $1,805,255.43 to $1,805,355.43; `summary.estates[0].nominal.taxOnShares`
$837,100.93 to $837,149.82; `summary.milestones[1].nominal.afterTaxEstate` $976,678.52 to $976,729.63;
`summary.milestones[1].nominal.combined` $1,813,779.45 to $1,813,879.45; `summary.milestones[1].nominal.corporations`
$1,805,352.93 to $1,805,452.93; 68 more, nominal and real, each following from the subscription.

2026-12-11, the increased GST/HST credit indexed from July 2027 (ITA s. 117.1(2)(m.1), "for a taxation year that begins
after 2026": the year an amount of s. 122.5 is used for is the one its July falls in, docs/model/sales-tax-credits.md;
the credit's figures SalesTaxCreditModelComparisonTest checks against the law): July 2027's amounts and thresholds carry
2027's factor, where they were July 2026's, and each later July one factor more. The calendar year's groceries and
essentials benefit, nominal: 2027 p1 $562.00 to $573.50; 2028 p1 $562.00 to $573.50. The household needs that much less
from the corporation: 2028's non-eligible dividends are $23.00 smaller ($68,103.06 to $68,080.06), 2027's extra $11.50
of cash and 2028's own $11.50, the tax on them and the refund with them, and the shares' value and their tax at the
death by what the corporation keeps.
