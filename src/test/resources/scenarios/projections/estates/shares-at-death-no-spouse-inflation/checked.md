Checked by hand (2026-12-01), after the engine ran: shares-at-death-no-spouse at 2% inflation, Sam living to the end of
2028, to pin what an earlier estate holds in real terms (docs/model/estates.md, Conventions: the owner's decision of
2026-11-30: its holding fixed in nominal dollars, not growing).

- Alex's estate winds HoldCo up on January 1, 2027 and is paid $100,000, a non-eligible dividend (s. 84(2)) taxed in its
  2027 T3 (a graduated rate estate, no personal credits; its loss carried back, the gain on the final return nil),
  grossed up 15% to $115,000. The 2027 brackets are 2026's unrounded amounts × 1.020 (the government indexing, inflation
  by default, its ratio to three decimals), to the dollar (ITA s. 117.1; tax/personal/2026/*.json `unrounded`):
  - Federal: $58,522.50 → $59,693. 14% × $59,693 = $8,357.02 and 20.5% × $55,307 = $11,337.935, $19,694.955, less the
    dividend credit, 9/13 of the $15,000 gross-up, $10,384.615 (s. 121(b)): $9,310.34.
  - Ontario: $53,891.22 → $54,969 and $107,785.13 → $109,941. 5.05% × $54,969 = $2,775.9345, 9.15% × $54,972 =
    $5,029.938 and 11.16% × $5,059 = $564.5844, $8,370.4569. The surtax tiers $5,818.16 → $5,935 and $7,446.25 → $7,595:
    20% × $2,435.4569 + 36% × $775.4569 = $766.2559. Less the dividend credit, 15.2283% × $15,000 = $2,284.245 (Taxation
    Act, 2007 s. 19.1(a.4), years ending after 2026): $6,852.47.
  - $16,162.81, against $16,452.45 at no inflation (shares-at-death-no-spouse). It holds $100,000 − $16,162.81 =
    $83,837.19, `netWorth.estates` in 2027 and again in 2028, nominal.
- Real, deflated by the year's inflation factor: 2027 $83,837.19 / 1.02 = $82,193.32; 2028 $83,837.19 / 1.0404 =
  $80,581.69, falling by the year's 2% while the nominal holding stands still.
- `combined` and `total` add Sam's household (the engine's, its credits indexed): 2027 nominal $50,607.50 + $83,837.19 =
  $134,444.69, real $49,615.20 + $82,193.32 = $131,808.52; 2028 nominal $51,253.50 + $83,837.19 = $135,090.69, real
  $49,263.26 + $80,581.69 = $129,844.95.

The engine agreed with every figure above.
