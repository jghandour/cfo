Checked by hand when added (2026-10-27), as corporation-close (hand-checked) plus a $100 monthly phone, 60% paid by
OpCo, which closes on 2026-06-30, and $5,000 in Alex's chequing. Each number below is checked as its difference from
corporation-close's response; nothing else differs.

- OpCo pays its share on the payments to its closing only: Jan 15 to Jun 15, 6 × $60 = $360, a business expense deducted
  in full (`householdExpenses` 360). Nothing is booked to it after it closes: no CORPORATE_SHORTFALL.
- The household pays 6 × $40 to June and 6 × $100 from July 15: $840 in 2026, then 12 × $100 = $1,200 in 2027. Chequing
  5,000 − 840 = 4,160, then 4,160 − 1,200 + corporation-close's 600.50 = 3,560.50.
- OpCo: active business income and taxable income each $360 lower (49,229.04; 69,229.04). Federal basic tax
  (`tax/corporate/2026/federal.json`; ITA ss. 123, 124, 125) 38% × 69,229.04 = 26,307.04, abatement 10% = 6,922.90,
  small business deduction 19% × 49,229.04 = 9,353.52: federal tax 32.40 lower (9% of 360). Ontario basic tax
  (`tax/corporate/2026/on.json`) 11.5% × 69,229.04 = 7,961.34; its small business deduction falls by 31.69, the 8.8041%
  per dollar corporation-close's 4,365.87 on 49,589.04 gives: Ontario tax 9.71 lower. Net tax 9,699.89 − 42.11 =
  9,657.78.
- The pay-up to HoldCo is 360 − 42.11 = 317.89 lower, all non-eligible (189,571.26; the capital dividend stays 30,000);
  HoldCo's tax on it is unchanged (6,133.33), so its net assets are 183,437.93.
- At Alex's death the shares are worth 317.89 less: taxable capital gain 158.95 lower (94,785.63). Federal tax
  (`tax/personal/2026/federal.json`) 20.5% × 158.95 = 32.58 lower; Ontario (`tax/personal/2026/on.json`) 9.15% × 158.95
  = 14.54 lower, and the Ontario surtax (20% over $5,818 of Ontario tax, Taxation Act, 2007 s. 16(1)) of 0.80
  corporation-close paid falls away: provincial tax 5,822.75 − 15.34 = 5,807.41. Tax on the shares 19,929.11 − 47.92 =
  19,881.19.
- After-tax estate 170,560.54 + 2,960 (chequing) − 317.89 (shares) + 47.92 (tax) = 173,250.57.
