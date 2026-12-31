# A person's loss on their shares at death, a dividend on no class shared over their classes while a dependant holds some (s. 112(3)(a))

Worked from the law before the engine ran (2026-12-04). ITA s. 69(1), 70(5), 83(2), 112(3)(a), 112(3.01), read in
src/test/resources/law/; the dividend on no class shared over the classes by the convention in
docs/model/corporations.md. Before the fix, the projection crashed here: sharing the dividend, it looked for the death
of every holder of the corporation's shares, and Kid, a dependant, has none in the plan.

Alex, single, holds 100 of OpCo's common shares (cost $30,100) and 10 preferred redeemable for $5,000 (cost $6,000,
paid-up capital $1,000). Kid, a dependant, holds the other 100 common (cost $100); the common's paid-up capital is $200.
OpCo holds $42,100 of cash earning nothing and opens with a $22,000 capital dividend account. On July 1, 2026 it pays
Alex a $22,000 capital dividend declared on no class (an income from it). Alex dies on December 31, 2027, the plan's
deaths falling on their year's last day: his shares are deemed disposed of at their fair market value immediately before
(s. 70(5)(a)).

## The 2026 dividend, by class

- Alex holds 110 shares that day: 100 common, 10 preferred. The $22,000 shared by them: $20,000 on the common, $2,000 on
  the preferred. Kid's common shares take none of it: the dividend is Alex's.
- It is within the account: all of it elected under s. 83(2), no taxable dividend. Alex holds more than 5% of each
  class, so s. 112(3.01) leaves none of it out.
- OpCo is left with $20,100.

## Immediately before the death

- The preferred shares are worth their $5,000 redemption value, paid first; the common the rest, $15,100, $75.50 a
  share: Alex's 100, $7,550.

## s. 112(3)(a), share by share

- Preferred: proceeds $5,000, cost $6,000, a $1,000 loss; (i) $2,000, (ii) $1,000 less no taxable dividend, $1,000:
  $1,000 off, no loss.
- Common: proceeds $7,550, cost $30,100, a $22,550 loss; (i) $20,000, (ii) $22,550: $20,000 off, a $2,550 loss.
- Together a $2,550 loss at the death (the estate's `sharesGain`, -$2,550).

The rest (what the estate does with the shares, its taxes, what reaches the heirs) is the shares at death calculator's
on the holding, its model's comparison checking it (SharesAtDeathModelComparisonTest), recorded from the engine.

The engine agreed when first run: `sharesGain` -$2,550.
