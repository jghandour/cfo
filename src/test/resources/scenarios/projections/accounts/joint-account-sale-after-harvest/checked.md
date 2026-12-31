Checked by hand when added (2026-11-09), worked from the Act before the engine ran: ITA s. 40(1)(a)(i) and (b)(i) (each
property's gain or loss is its proceeds less the adjusted cost base "of the property" immediately before), s. 54
"adjusted cost base", s. 38 (half taxable).

Alex and Sam hold a joint account half each: an equity fund worth $20,000 that cost $10,000 and a bond fund worth
$40,000 that cost $42,000, each holder's half at half the cost. No returns, no other income; both die at the end of
2027, the account empty by then.

- 2026, March 1: a $6,000 roof sells a tenth of each fund: the equity's $2,000 at $1,000, a $1,000 gain; the bonds'
  $4,000 at $4,200, a $200 loss. $800 net, $400 each.
- 2026, December 31: loss harvesting sells as much of the bond fund's $1,800 loss ($36,000 at $37,800) as offsets each
  holder's $400 of gains: $800 of loss, four-ninths of the units ($16,000 at $16,800), switched into a similar fund at
  $16,000. The bond fund kept: $20,000 at $21,000; the switched fund: $16,000 at $16,000, a different property
  (docs/model/projection.md). Each holder's 2026 lines: $400 less $400, nil.
- 2027, March 1: a $54,000 renovation sells everything left. The equity fund, $18,000 at $9,000: $9,000 of gain; the
  bond fund, $20,000 at $21,000: $1,000 of loss; the switched fund, $16,000 at $16,000: nil. $8,000 net, $4,000 each
  (line 13200), $2,000 taxable each: under the basic personal amount, no tax.

The case it pins: each holder's own cost base of a holding with a switched part is split between its two properties as
the holding's is (`PropertyTrades.costs`). Before, a joint holder's cost sold of the bond holding was keyed to the bond
fund alone, its switched part's cost in it as well as in the switched fund's: the capital property calculator saw the
bond fund's half at $18,500 ($10,500 its own and $8,000 the switched fund's), so each holder's 2027 line was $4,000 loss
instead of $4,000 gain.
