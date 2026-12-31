Checked by hand: the `EQUALIZE` split. Alex and Sam (60) each hold a $100,000 RRSP, the sources Alex's then Sam's, split
`EQUALIZE`. Alex receives a $20,000 non-eligible dividend on January 15; a $40,000 renovation on March 1; both die
December 31, 2026. No returns or inflation.

- March 1: chequing has the dividend's $20,000, so $20,000 is drawn net. `EQUALIZE` draws from whoever has the lowest
  income so far this year until their incomes are level, then evenly (`Drawdown.Split`): Alex's $20,000 received (the
  dividend's amount, not its grossed-up one) against Sam's nothing, so with Alex drawing x and Sam $20,000 + x, x × 0.9
  + ($20,000 + x) × 0.7 = $20,000 (withholding 10% up to $5,000, 30% over $15,000; Reg. 103(4), registered/rrsp.json):
    x = $3,750. Alex $3,750 ($375 withheld), Sam $23,750 ($7,125 withheld).
- The deaths: the RRSPs' rest is income (ITA s. 146(8.8)): Alex $96,250, Sam $76,250.
- Alex: $100,000 + the dividend grossed up 15%, $23,000 (s. 82(1)): $123,000. Federal 14% × $58,523 + 20.5% × $58,522 +
  26% × $5,955 = $21,738.53, less 14% × $16,452 = $2,303.28, less the dividend credit 9.0301% × $23,000 = $2,076.92:
  $17,358.33. Ontario 5.05% × $53,891 + 9.15% × $53,894 + 11.16% × $15,215 = $9,350.79 less 5.05% × $12,989 = $655.94:
  $8,694.85; surtax 20% × $2,876.85 + 36% × $1,248.85 = $1,024.96; less the dividend credit 2.9863% × $23,000 = $686.85:
  $9,032.96; health premium $750 (tax/personal/2026/federal.json, on.json). Total $27,141.29.
- Sam: $100,000. Federal $8,193.22 + 20.5% × $41,477 = $16,696.01, less $2,303.28: $14,392.73. Ontario $2,721.50 + 9.15%
  × $46,109 = $6,940.47, less $655.94: $6,284.53; surtax 20% × $466.53 = $93.31; health premium $750. Total $21,520.57.
- Chequing: $20,000 + $3,375 + $16,625 + $172,500 = $212,500 in; $40,000 + $41,161.86 (tax less $7,500 withheld) out:
  $131,338.14.
