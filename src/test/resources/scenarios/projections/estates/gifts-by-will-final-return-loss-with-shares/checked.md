Checked by hand when added (2026-12-06), every figure below worked from the request before the engine ran, from ITA s.
3, s. 111(1)(a), (8) "non-capital loss", s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)(A), "total gifts"
(a)(ii), (iii), s. 118.1(3), (4.1)(a), (5), (5.1), ss. 70(5), 82(1)(b), 83(2), 84(2), 112(3.2), 121, 152(6)(c), 164(6)
and the Taxation Act, 2007 ss. 9(21), 19.1(a.4).

`gifts-by-will-last-death-with-shares`'s Alex (a $100,000 salary in 2026 and 2027, dying December 31, 2027, the plan's
last year, s. 70(5)), with three changes: the will gives $60,000 to charities (`charitableGiftsByWill`, inflation nil);
HoldCo holds $120,000 of cash with a $70,000 capital dividend account (no paid-up capital, cost base, refundable tax or
GRIP); and on June 30, 2027 Alex pays $118,873 of interest on money borrowed for a non-registered account that earns
nothing and is worth its $10,000 cost (a carrying charge, s. 20(1)(c); no gain at the death). What this scenario pins is
the gifts of a death decided after the run going back to the year before with the final return's non-capital loss taken
first, not booked (docs/model/estates.md, Conventions, Gifts before the shares): the loss, decided after the shares on
the way's gain, finds the year before's income the gifts left it. The 2026 return before gifts and the tables are
`gifts-carried-back-last-death`'s and `gifts-by-will-last-death-with-shares`'s, checked there: 2026 taxable income
$98,873, federal tax on it $16,464.97, credits $3,351.23 (net $13,113.74), Ontario $6,837.35 less $890.39 = $5,946.96, a
$25.79 surtax and the $750 premium: $19,836.49 as filed.

- **The final return without the shares** (2027): employment income $100,000 less the $1,127 enhanced CPP deduction
  (subdivision e) is s. 3(c)'s $98,873; the property's loss is the $118,873 of interest (s. 3(d)): net income nil. Its
  non-capital loss is E − F, $118,873 − $98,873 = $20,000 (s. 111(8)). No tax, so it claims none of the will's gifts.
- **The gifts before the shares**: the year before's claim is chosen with the $20,000 carried back to it first (T1A
  line, s. 111(1)(a)), not booked. 2026's taxable income $78,873: federal $16,464.97 − 20.5% × $20,000 = $12,364.97,
  less $3,351.23 (the age amount on net income, which the loss doesn't touch): $9,013.74. The claim its federal tax can
  use: $200 + ($9,013.74 − $28) / 29% = $31,185.31 (credit $28 + $8,985.74 = $9,013.74; $31,185.30 at the cent, below).
  Without the loss first (the engine before this change) it was $45,323.23, the whole of 2026's federal tax.
- **Its refund**, booked on 2026 as filed (no loss in yet): federal $13,113.74 − $9,013.74 = $4,100.00; Ontario
  $5,946.96 less the gift credit $10.10 + 11.16% × $30,985.31 = $3,468.06: $2,478.90, under the surtax's threshold, and
  the premium: $3,228.90. 2026 now $7,328.90; `giftCarryBacks.p1` gifts $31,185.31, refund $19,836.49 − $7,328.90 =
  $12,507.59. The gifts left: $60,000 − $31,185.31 = $28,814.69.
- **The shares**: a gain at death of $120,000 ($60,000 taxable); the wind-up's s. 84(2) dividend $120,000, of which the
  $70,000 CDA elected a capital dividend (s. 83(2)) and $50,000 non-eligible, $57,500 grossed up. The estate's cost
  $120,000, proceeds nil, loss $120,000, cut by s. 112(3.2)(a): the lesser of the capital dividends ($70,000) and the
  loss less the taxable dividends ($70,000), less half the lesser of the loss and the gain ($60,000): $10,000. The T3 in
  each way below has the same $57,500: federal 14% × $57,500 = $8,050.00 less the dividend credit 9/13 × $7,500 =
  $5,192.31: $2,857.69; Ontario 5.05% × $53,891 + 9.15% × $3,609 = $2,721.50 + $330.22 = $3,051.72 less 15.2283% ×
  $7,500 = $1,142.12: $1,909.60, no surtax. The least claim leaving its tax least clears Ontario: $200 + ($1,909.60 −
  $10.10) / 11.16% = $17,220.61, within the $28,814.69 left and 75% of its income ($43,125), the federal credit
  ($4,963.98) past its $2,857.69: the T3's tax nil, $11,594.08 of the gifts unclaimed (lost: no later T3).
  - Loss carry-back: the $110,000 left of the loss carried back in full (s. 164(6); the full excess where equal):
    $10,000 of gain stays, $5,000 taxable, met by the final return's loss: net income nil, no tax. `taxOnShares` nil.
  - 50% solution: a capital dividend over $60,000 cuts the loss by the excess and leaves it as gain, which the $20,000
    loss meets at no cost up to the whole $70,000; the T3's tax is nil across that range, so the greatest, $70,000 (the
    policy's tie), and it is the loss carry-back exactly: `taxOnShares` nil.
  - Double tax: the $60,000 taxable gain against the $20,000 loss leaves net income $40,000 (the age amount whole):
    federal 14% × $40,000 = $5,600 less 14% × $31,841.57 of credits ($16,452 + $9,208 + $3,519.45 + $1,161.12 + $1,501)
    = $4,457.82: $1,142.18, which takes gifts the T3 would otherwise claim at the same rates, and an Ontario health
    premium of $450 no credit reduces: more than nil.
  - The way: MOST_TO_HEIRS, every way paying the estate $120,000 with no refund forgone, so the least `taxOnShares`: the
    loss carry-back and the 50% solution tie at nil, and the first in the policy's order, LOSS_CARRY_BACK, is taken. A
    50% solution leaving a final-return loss to go back always ties the loss carry-back this way: a gain the loss meets
    costs the final return nothing, so its capital dividend goes to the whole CDA, where the two are the same; the way
    can't be the 50% solution alone with such a loss.
- **The loss after the shares**: the final return with the $5,000 taxable gain has a non-capital loss of $118,873 −
  ($100,000 + $5,000 − $1,127) = $15,000, all of it carried back to 2026 (the year before's claim given as assessed,
  nothing raised again): `lossCarryBacks.p1` `nonCapitalLosses` 2026 $15,000. 2026: federal $16,464.97 − $3,075.00 −
  $3,351.23 − $9,013.74 = $1,025.00 (the $5,000 of the loss the gain took leaves 20.5% × $5,000 the gifts sized on the
  whole loss didn't take: the convention's cost); Ontario $5,946.96 − 9.15% × $15,000 − $3,468.06 = $1,106.40, plus the
  premium (still $750): $1,856.40. Refund $7,328.90 − $2,881.40 = $4,447.50 ($15,000 at 20.5% + 9.15%). With the gifts
  sized as before (all 2026's federal tax), the loss would have saved Ontario's 9.15% alone.
- The estate: `charitableGiftsByWill` $60,000; `donationsClaimedByTheDeceased` $31,185.31; the T3's claim $17,220.61;
  `refund` the gifts' $12,507.59 and the loss's $4,447.50. Ontario's s. 9(21) gift credit raise doesn't reach this plan:
  the final return has no tax in the way taken.

Compared with the engine's figures after it ran (2026-12-06): the way (LOSS_CARRY_BACK), `taxOnShares`,
`sharesFinalReturnTax` and `sharesEstateTax` nil, 2027's non-capital loss $15,000 carried back to 2026 with a $4,447.50
refund, the gifts' refund $12,507.59, and 2026's and the T3's taxes as worked. Two claims differ by cents, both the hand
check's: each is the least claim whose credit, written at the cent (half up), takes the tax, where the check divided
unrounded and rounded the claim up. 2026's is $31,185.30 (29% × $30,985.30 = $8,985.737, $8,985.74 at the cent; the
credit, the taxes and the refunds as worked), leaving $28,814.70; the T3's is $17,220.57 (11.16% × $17,020.57 =
$1,899.4956, $1,899.50; its federal credit $4,963.97), leaving $11,594.13 carried forward. The estate's `refund`,
$38,636.24, holds the gifts' and the loss's $16,955.09 (2027's `taxOwing` and `reassessedTax`, -$16,955.09) and the
final return's own balance (its tax nil against what was withheld), read from the response; `afterTaxEstate` and
`toHeirs` $334,898.51 and the probate, $3,435, read from it too.
