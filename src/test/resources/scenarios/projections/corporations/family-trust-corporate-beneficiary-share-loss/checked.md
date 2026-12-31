# A family trust's listed shares at a loss on its 21-year day, dividends on them designated to a corporation

Worked from the law before the engine ran (2026-12-04), but for one figure worked again after it, as said below. As
family-trust-corporate-beneficiary-investments (Alex and HoldCo, all of whose shares Alex holds, beneficiaries, EQUAL),
but the trust, created December 31, 2005, holds ACME shares worth $100,000 that cost $120,000, owned since January 1,
2026, paying 4% in eligible dividends and nothing else (price flat), the trust and its persons owning more than 5% of a
class of ACME (`moreThanFivePercentOfAClassOwned`, so s. 112(3.32)(a) never leaves the dividends out). Its 21-year day
is December 31, 2026 (s. 104(4)(b)). Ontario.

## 2026: the reduction

- December 31: ACME pays $4,000 of eligible dividends, reinvested in ACME (cost $124,000, value $104,000). EQUAL pays
  each beneficiary $2,000, designated as eligible dividends (s. 104(19), box 49): HoldCo's part of the year's eligible
  dividends is half, so half of each dividend is designated to it (the convention, each type apart).
- The payout's sale of $4,000 of ACME, at its average cost (s. 47): $4,769.23, a loss of $769.23. The trust bought ACME
  the same day (the reinvestment), so s. 40(3.4) suspends what s. 112(3.2) leaves of it; the T3 shows none of it.
- The end of the day: the s. 104(4) deemed disposition of the rest at its value, $100,000, cost $119,230.77: a loss of
  $19,230.77. s. 112(3.2)(b)(i): the taxable dividends received on the shares and designated to a corporation, not left
  out by (3.32) (more than 5%): of HoldCo's $2,000, the part on the shares disposed of. (a) is nil: no capital
  dividends. The loss is $19,230.77 less that part, the T3 working it per property (B82: ACME its own holding).
- Worked again after the engine ran: before it ran the part was $1,920 (the sale taking 4% of the dividends, as if the
  reinvested units were bought after it). The engine's sale takes its part of every unit held that day alike, the
  reinvested ones among them (docs/model/capital-property.md, In the projection: the units of a property identical, none
  identified as sold): $4,000 of $104,000, so the shares disposed of at the day's end carry $2,000 × 100,000 ÷ 104,000 =
  $1,923.08. The loss $17,307.69; an allowable capital loss of $8,653.85, the trust's net capital loss (it can't
  allocate a loss, s. 104(21)), carried forward.
- T3: income $4,000 of eligible dividends, all allocated; no tax. HoldCo's slip box 49 $2,000.
- HoldCo: a $2,000 eligible dividend on its Schedule 3 from the trust's investments, not connected, deducted under s.
  112(1); Part IV 38 1/3%, $766.67, written $767 (whole dollars).

## 2027: no reduction

- The shares reacquired at $100,000 (s. 104(4)). December 31: $4,000 of dividends, reinvested; $2,000 to each
  beneficiary; the payout's sale of $4,000 at its average cost, $4,000: no loss, so nothing for s. 112(3.2) to reduce.
- T3: the 2026 net capital loss carried, $8,653.85, unused (no gains). HoldCo as 2026: Part IV $767.

The engine agreed with every figure above.

2026-12-04, the batch 6 merge: HoldCo's `dividendsReceived` now holds the eligible dividends the trust designated to it
out of its investments' income (B95), and the trust's slip to HoldCo has no gross-up or credit boxes (box 18 a
corporation, increment 7); `engine.tables` lists `CAPITAL_PROPERTY_RULES` in place of `ESTATE_RULES` (the stop-loss
rule's (a)(iii) half, `tax/capital/federal.json`). Re-recorded; no other figure moved.

2026-12-04, the review: the year's investment income no longer holds the eligible dividends the trust designated to
HoldCo out of its investments' income, which its `dividendsReceived` holds (B95 had them in both, the invariants'
`givesEachCorporationsYear` finding the year's total over its return's): its investment income is the slip's box 26 and
foreign income alone. Re-recorded; its tax and every other figure the same.
