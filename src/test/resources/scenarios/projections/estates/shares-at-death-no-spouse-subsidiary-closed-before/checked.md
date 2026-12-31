Checked by hand (2026-12-01), after the engine ran: shares-at-death-no-spouse with OpCo, held whole by HoldCo, $20,000
of cash, closing on June 30, 2026, before Alex's death at the end of 2026 and his estate's wind-up of HoldCo on January
1, 2027: a subsidiary's closing before the wind-up is its own (the case EarlierEstatesTest had; the closing after it is
projections/validation/invalid-dissolved-subsidiary-closing-after-the-wind-up).

- OpCo's closing, a winding-up into its parent under s. 88(1) (HoldCo holds every share): as the projection has it, it
  pays out before its winding-up begins (docs/model/corporate-tax.md, Conventions), its $20,000 a non-eligible dividend
  (no paid-up capital, no GRIP), HoldCo's shares in it then disposed of at their cost base, no gain (s. 88(1)(b)(ii)).
  HoldCo includes the dividend and deducts it (s. 112(1): `taxableDividendsDeductible` $20,000, taxable income nil);
  connected to OpCo (s. 186(4)), its Part IV is its share of OpCo's dividend refund, nil (s. 186(1)(b)). OpCo has no
  2027 row; HoldCo ends 2026 with $120,000 (`corporations` $120,000).
- Alex's shares at his death: HoldCo's wind-up pays his estate $120,000, the loss carry-back taken (the gain on his
  final return carried away, its tax nil), the dividend taxed in the estate's 2027 T3 (a graduated rate estate, no
  personal credits) grossed up 15% to $138,000, at 2026's brackets (indexing at the plan's nil inflation leaves them as
  they are):
  - Federal: 14% × $58,523 = $8,193.22, 20.5% × $58,522 = $11,997.01, 26% × $20,955 = $5,448.30: $25,638.53, less the
    dividend credit, 9/13 of the $18,000 gross-up, $12,461.538 (s. 121(b)): $13,176.99.
  - Ontario: 5.05% × $53,891 = $2,721.4955, 9.15% × $53,894 = $4,931.301, 11.16% × $30,215 = $3,371.994: $11,024.7905;
    surtax 20% × ($11,024.7905 − $5,818) + 36% × ($11,024.7905 − $7,446) = $1,041.3581 + $1,288.3646 = $2,329.7227; less
    15.2283% × $18,000 = $2,741.094 (Taxation Act, 2007 s. 19.1(a.4)): $10,613.42.
  - `taxOnShares` $23,790.41; the estate holds $120,000 − $23,790.41 = $96,209.59 (`netWorth.estates` 2027,
    `familyShares`).
- Sam as in shares-at-death-no-spouse: household $50,411.50, probate $15, `afterTaxEstate` $50,396.50; `toHeirs`
  $50,396.50 + $96,209.59 = $146,606.09; 2027 `combined` $50,411.50 + $96,209.59 = $146,621.09.

The engine agreed with every figure above.
