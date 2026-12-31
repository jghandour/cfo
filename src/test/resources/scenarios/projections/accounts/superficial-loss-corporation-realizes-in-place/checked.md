Checked by hand when added (2026-11-18), worked from the Act before the engine ran, as harvest-suspended-corporation
reads s. 54 and s. 53(1)(f).

Alex holds all of HoldCo. Alex's broker holds $10,000 of XEQT at a cost of $15,000; HoldCo's investments hold $20,000 of
XEQT at a cost of $10,000, of which it realizes $4,000 of gain on purpose on December 31, 2026. Alex sells $5,000 of
XEQT on December 15, 2026. No returns; Alex dies at the end of 2027.

- 2026, December 15: Alex sells half his XEQT, $5,000 at a cost of $7,500, a $2,500 loss.
- 2026, December 31: HoldCo's $4,000 gain realized in place sells two-fifths of its XEQT ($4,000 of its $10,000
  unrealized gain), $8,000 at a cost of $4,000, and buys it back at once: an acquisition of the property Alex sold,
  within 30 days after his sale, by a corporation he controls (affiliated, s. 251.1(1)(b)), which still owns it 30 days
  after the sale. Alex's loss is a superficial loss (s. 54 "superficial loss" (a), (b)), $8,000 of units acquired
  covering all $5,000 he sold, so it's nil (s. 40(2)(g)(i)): his 2026 `sharesGainOrLoss` is $0. HoldCo's gain is $4,000,
  $2,000 taxable (Schedule 1's and Schedule 7's `taxableCapitalGains`, the CDA's $2,000), its cost base $14,000.
- s. 53(1)(f): the $2,500 is added to the cost of HoldCo's XEQT, the substituted property it acquired, HoldCo taking it
  as its next year starts (the engine's convention for another owner's addition, `TradeRecord`): $16,500 in 2027.
- 2027, December 31: Alex's death disposes of his remaining $5,000 of XEQT at its value (s. 70(5)(a)), a $2,500 loss on
  its $7,500 cost: his final return's `sharesGainOrLoss` is -$2,500.

The test of the realize-in-place's trades for a corporation (CorporateYearRun.realize), as the household's already were
(AccountMoves.realize): before it, HoldCo's sale and buy-back weren't among its trades, so Alex's loss was allowed.
