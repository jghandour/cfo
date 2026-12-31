# A family trust pays out its investments' income to a person and a corporation

Worked from the law before the engine ran (2026-12-04). As family-trust-investments-paid (the trust's $100,000 of
holdings earn 2% interest, 2% eligible dividends and 1% capital gains distributed, reinvested; Alex dies December 31,
2027), but HoldCo, all of whose shares Alex holds, is a beneficiary beside him, the allocation EQUAL. HoldCo has no
business, no other income and pays no dividend. Ontario.

## The trust, each year (2026 and 2027 alike)

- The holdings earn $5,000: interest $2,000, eligible dividends $2,000, capital gains distributed $1,000. EQUAL pays
  each beneficiary half on December 31 (s. 104(24): paid in the year), HoldCo existing that day (Payable): $1,000 of
  interest (box 26, s. 104(13)(a)), $1,000 of eligible dividends designated (s. 104(19), box 49), $500 of gains
  designated (s. 104(21), box 21) to each. The $5,000 is sold out of the holdings at cost: no gain.
- T3: net income $2,000 + $2,760 + $500 = $5,260, all deducted (s. 104(6)(b): payable to a beneficiary, any
  beneficiary): no tax. Two slips, Alex's and HoldCo's (its id as recipient), each other income $1,000, eligible
  dividends $1,000, capital gains $500.

## Alex, each year

- T1: other income $1,000 (line 13000), taxable eligible dividends $1,380 (line 12000), taxable capital gains $250: net
  income $2,630, under the basic personal amount, no tax. The household's cash rises $2,500 each December 31.

## HoldCo, each year

- Its $2,500 arrives in its chequing on December 31 (CorporateFlow.FromTrustInvestments).
- Box 26 is income from property (s. 108(5)(a): "income of the beneficiary ... from a property that is an interest in
  the trust"): $1,000 of aggregate investment income.
- Box 49: a taxable dividend on the listed payers' shares it is deemed to receive (s. 104(19)), from corporations it
  isn't connected with (s. 186(4): it owns none of their shares): a Schedule 3 row of $1,000 eligible, deducted under s.
  112(1) (line 320 $1,000), Part IV 38 1/3% (s. 186(1)(a)): $383.33, written $383 (Schedule 3 in whole dollars, B30).
  GRIP up $1,000 (E(a), an eligible dividend received); ERDTOH up by the Part IV tax on it.
- Box 21: a capital gain of $500 (s. 104(21)), taxable $250, aggregate investment income; its CDA up $250 (s. 89(1)
  "capital dividend account" (a)(i.1), the distribution past the designated taxable gain).
- Taxable income $1,000 + $1,000 + $250 − $1,000 = $1,250, all aggregate investment income: federal Part I at 38% less
  the 10% abatement plus the 10 2/3% additional refundable tax, $483.33; Ontario's general rate 11.5%, $143.75. NERDTOH
  up 30 2/3% of $1,250, $383.33. No dividend paid: no refund. The year's tax paid from its cash after the year.

## Moved

- Against family-trust-investments-paid, Alex's slip and income are halved; HoldCo appears with the figures above.

The engine agreed with every figure above: HoldCo's federal tax $483 (basic $475, abatement $125, additional refundable
tax $133), Ontario's $144, Part IV $383, NERDTOH and ERDTOH each up $383, GRIP $1,000, CDA $250, its year's investment
income $1,000 (box 26; the dividends among its dividends received) and gains distributed $500.

2026-12-04, the batch 6 merge: HoldCo's `dividendsReceived` now holds the eligible dividends the trust designated to it
out of its investments' income (B95: `FromTrustInvestments` among its dividends received, as its Schedule 3 rows have
them), and the trust's slip to HoldCo has no gross-up or credit boxes (box 18 a corporation, increment 7);
`engine.tables` lists `CAPITAL_PROPERTY_RULES` in place of `ESTATE_RULES` (the stop-loss rule's (a)(iii) half,
`tax/capital/federal.json`). Re-recorded; no other figure moved.

2026-12-04, the review: the year's investment income no longer holds the eligible dividends the trust designated to
HoldCo out of its investments' income, which its `dividendsReceived` holds (B95 had them in both, the invariants'
`givesEachCorporationsYear` finding the year's total over its return's): its investment income is the slip's box 26 and
foreign income alone. Re-recorded; its tax and every other figure the same.
