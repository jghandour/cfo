# A freezor's loss on the frozen shares at their death, the old shares' dividends on them (s. 112(3)(a), (7))

Worked from the law before the engine ran (2026-12-04). ITA s. 70(5), 84(2), 86(1), 112(3)(a), 112(7), read in
src/test/resources/law/.

Alex, single, holds all of OpCo's shares: 100 common (cost $160,000, paid-up capital $100; $30,000 of capital dividends
received on them before the plan). OpCo holds $200,000 of cash, earning nothing, with no capital dividend account or
GRIP. On June 30, 2026 it pays a $5,000 non-eligible dividend on the common shares (a class dividend). On January 1,
2027 Alex freezes it: his common shares exchanged for frozen shares redeemable for $150,000 (s. 86), and he subscribes
$100 for 100 new growth shares out of his chequing. He dies on December 31, 2027 (the plan's deaths fall on their year's
last day), its last death: his shares are deemed disposed of immediately before it (s. 70(5)(a)), and his estate winds
OpCo up.

## The exchange

- The frozen shares are the only shares Alex receives for his common: their cost is his common's, $160,000 (s.
  86(1)(b)), their paid-up capital the common's, $100. The growth shares cost $100, their paid-up capital $100.

## Immediately before the death

- OpCo holds $195,100: the $200,000 less the $5,000 dividend, with the $100 subscribed. The frozen shares are worth
  their $150,000 redemption value, paid first; the growth shares the rest, $45,100.

## s. 112(3)(a), share by share, (7) on the frozen shares

- Frozen shares: deemed proceeds $150,000, cost $160,000, a $10,000 loss. By s. 112(7) they are the common shares they
  were exchanged for: the common's dividends were received on them, all of them (the frozen shares the only new shares
  given for the common, (7)(a)): the $30,000 of capital dividends before the plan and 2026's $5,000 non-eligible one.
  None was received on the frozen shares themselves. (i) $30,000; (ii) the $10,000 loss less the $5,000 taxable
  dividend, $5,000: $5,000 off, a $5,000 loss. (7)(b): the $5,000 the old shares' dividends take off is within the
  common's $160,000 cost immediately before the exchange.
- Growth shares: deemed proceeds $45,100, cost $100: a $45,000 gain.
- Together a $40,000 gain at the death (the estate's `sharesGain`), $5,000 of it less for the dividends. Read on the
  residual shares, as the engine did before, the old shares' dividends would take nothing off (the growth shares have a
  gain): a $35,000 gain.

The rest (the estate's wind-up of OpCo, the ways out and their taxes, what reaches the heirs) is the shares at death
calculator's on that holding, its model's comparison checking it (SharesAtDeathModelComparisonTest), re-recorded from
the engine.

The engine agreed when first run: `sharesGain` $40,000.
