Checked by hand when added (2026-10-11):

> Scenarios corporate-funding-split (levelling, then a cap) and corporate-fill-bracket (CDA, then non-eligible dividends
> grossed up to the target) were checked by hand.

Checked again on 2026-10-24: a corporation's top-up now pays its topUpType, TAXABLE by default (eligible up to GRIP,
then non-eligible; never capital), from what the year's other dividends leave, instead of sharing AUTO's order (capital
first). HoldCo has no GRIP and pays no other dividends, so the top-up is all non-eligible: 43,478.26, grossed up by 15%
(`tax/personal/2026/federal.json`) to the 50,000 floor exactly (43,478.26 × 1.15 = 50,000.00); the CDA's 10,000 is no
longer paid out with it. So:

- HoldCo sells and pays 43,478.26 (was 53,478.26); its CDA closes at 10,000; its portfolio, net assets and the shares at
  death are 1,000,000 − 43,478.26 = 956,521.74 (10,000 more); Alex's chequing closes 10,000 lower (142,544.77).
- The household's dividends are 43,478.26 non-eligible, no capital; the tax on them is the same as before (capital
  dividends weren't taxed).
- Alex dies in 2026, so the shares' deemed gain is 10,000 larger on the same final return: half taxable at the top rates
  (`tax/personal/2026/federal.json` and `on.json`), federal 33% × 5,000 = 1,650.00 (netFederalTax 140,061.03 →
  141,711.03) and Ontario 13.16% × 1.56 (the surtax, Taxation Act, 2007 s. 16(1)) × 5,000 = 1,026.48: 2,676.48 more tax
  on the shares (228,491.75 → 231,168.23), and to heirs 2,676.48 less (869,824.76 → 867,148.28).
