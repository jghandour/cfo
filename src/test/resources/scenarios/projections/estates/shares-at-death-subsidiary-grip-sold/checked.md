Checked by hand (2026-11-11), worked from the law before the engine ran: an s. 88(1) subsidiary's route at a death's
hypothetical wind-up chosen with the way out, where distributing its property pays the parent's holders more but loses
its GRIP, whose eligible dividends the loss carry-back taxes lightly in the estate (ITA s. 88(1)(a), (b), (c), (d)(i),
89(1) "general rate income pool", 89(6), 89(14), 111(1)(b), 112(3.2), 129(1), 164(6), 186(1)(b), read in
src/test/resources/law/; the corporate rates as shares-at-death-subsidiary-property-distributed works them; 2027's
personal tables 2026's grown with no inflation).

Alex, 50, single, no other income, holds all of HoldCo (100 common shares, paid-up capital $8,000, cost $8,000), which
holds all of OpCo (no shares entered: one share, its cost and paid-up capital nil). OpCo holds $60,000 of cash, its GRIP
$60,000, and bonds worth $8,000 at a $20,000 cost; HoldCo holds investments worth $20,000 at an $8,000 cost. Nothing
earns anything. Alex dies at the end of 2026; the corporations wind up the day after, in 2027.

OpCo winds up into HoldCo under s. 88(1) (HoldCo holds every share), so either route is open:

- (A) OpCo sells its bonds: a $12,000 capital loss, its own net capital loss of $6,000 with no gains to carry back to
  (s. 111(1)(b)). It pays HoldCo its $68,000, no paid-up capital: $60,000 eligible (its GRIP, s. 89(14)), $8,000
  non-eligible; HoldCo, connected, pays no Part IV (OpCo has no refund, s. 186(1)(b)), its GRIP the $60,000 of eligible
  dividends it received (s. 89(1) "general rate income pool" E). HoldCo sells its investments: a $12,000 gain, $6,000
  taxable, Part I at 50.1667% $3,010.00, its non-eligible RDTOH $1,840.00, its CDA $6,000. It has $68,000 + $20,000 -
  $3,010 = $84,990: its $8,000 of paid-up capital returned, $6,000 as a capital dividend, $60,000 eligible (its GRIP),
  the rest non-eligible, $10,990 plus the refund, min($1,840, 38⅓% x the non-eligible dividends) = $1,840: $12,830
  non-eligible, $86,830.00 paid out.
- (B) OpCo distributes its cash and bonds to HoldCo at their cost amount, $80,000 (s. 88(1)(a), (c)), no dividend, its
  GRIP not HoldCo's until its next taxation year (s. 89(6)). HoldCo's wind-up sells both: $12,000 gain less $12,000
  loss, nothing taxable, no Part I, no RDTOH, no CDA; no gain on OpCo's shares (s. 88(1)(b), (d)(i): nil cost, nil
  paid-up capital). It pays out $88,000: $8,000 of paid-up capital, $80,000 non-eligible, no refund: $88,000.00.

(B) pays HoldCo's holder $1,170.00 more, so the parent's payout alone would take it (as the engine did before this
change), and Alex's shares are worth $88,000.00 immediately before the death (the wind-up paying them the most): a
$80,000 gain, $40,000 taxable on the final return. The routes against the ways out, the most to the heirs:

- (B), the pipeline: the note $88,000, no dividend, no refund kept (HoldCo has no RDTOH). The final return with the
  gain: federal 14% x $40,000 = $5,600 less 14% x $16,452 = $2,303.28, $3,296.72; Ontario 5.05% x $40,000 = $2,020 less
  5.05% x $12,989 = $655.9445, $1,364.0555, no surtax, no reduction (2 x $300 under it); health premium $450 (the
  $36,000 tier's cap): $5,110.7755. To the heirs $88,000 - $5,110.78 = $82,889.22. (B)'s loss carry-back taxes $80,000
  of non-eligible dividends in the estate: $92,000 grossed up, federal $15,056.005 - 9/13 x $12,000 = $6,748.31, Ontario
  $6,208.469 - 0.152283 x $12,000 (2027's credit) = $4,381.07, $11,129.39: $76,870.61.
- (A), the loss carry-back: the estate's cost $88,000, its proceeds the $8,000 of paid-up capital returned, a $80,000
  loss; the stop-loss rule cuts nothing ($6,000 of capital dividends, under half the lesser of the loss and the gain,
  $40,000; s. 112(3.2)(a)), so all $80,000 carries back (s. 164(6)) and the final return's gain is nil. The estate's T3
  for 2027: $60,000 eligible grossed up to $82,800, $12,830 non-eligible to $14,754.50, taxable $97,554.50. Federal 14%
  x $58,523 = $8,193.22 + 20.5% x $39,031.50 = $8,001.4575, $16,194.6775, less 6/11 x $22,800 = $12,436.3636 and 9/13 x
  $1,924.50 = $1,332.3462: $2,425.9677. Ontario 5.05% x $53,891 = $2,721.4955 + 9.15% x $43,663.50 = $3,995.1103,
  $6,716.6058, under its credits (0.363158 x $22,800 = $8,280.0024, 0.152283 x $1,924.50 = $293.0686): nil. To the heirs
  $86,830 - $2,425.9677 = $84,404.03. (A)'s 50% solution is the same (its $6,000 capital dividend already within
  $40,000), the tie the loss carry-back's; its pipeline forgoes the $1,840 refund and pays the gain's tax, its double
  tax both taxes.

(A) and the loss carry-back leave the heirs $1,514.81 more than (B)'s pipeline, so the wind-up sells: `sharesWay`
LOSS_CARRY_BACK, `shares` and `secondaryWill` $86,830.00, `sharesGain` $80,000.00, the final return's gain nil,
`sharesEstateTax` and `taxOnShares` $2,425.97; afterTaxEstate and toHeirs $84,404.03.

The engine then ran and agreed on every figure.
