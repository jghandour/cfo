Checked by hand (2026-11-01), gifts in the year of death: up to all of the year's income (ITA s. 118.1(1) "total
charitable gifts" (a): 75% of income, but the individual's income for the year in which they die), and the credit at 33%
on what's in the top bracket (s. 118.1(3)).

Alex, 75, single, holds $1,000,000 in chequing and a $1,000,000 RRSP (a RRIF from 71), gives $900,000 to a charity on
June 1, 2026 and dies December 31, 2026. No returns or inflation.

- Income: the RRIF's minimum at 75, 5.82% × $1,000,000 = $58,200, and the rest, $941,800, included at death: $1,000,000.
  The gift is all allowed ($900,000, under the year's $1,000,000; 75% would have allowed $750,000).
- Federal (`tax/personal/2026/federal.json`): 14% × $58,523 + 20.5% × $58,522 + 26% × $64,395 + 29% × $77,042 + 33% ×
  $741,518 = $303,976.05. Credits: the basic personal amount at its minimum, 14% × $14,829 = $2,076.06; the pension
  amount, 14% × $2,000 = $280 (the RRIF payment, at 65 or older); the gift 14% × $200 + 33% × $741,518 (the income over
  $258,482) + 29% × $158,282 = $290,630.72. $10,989.27.
- Ontario (`tax/personal/2026/on.json`): $2,721.50 + 9.15% × $53,894 + 11.16% × $42,215 + 12.16% × $70,000 + 13.16% ×
  $780,000 = $123,523.99 basic; credits 5.05% × ($12,989 + $1,796 pension) = $746.64 and the gift 5.05% × $200 + 11.16%
  × $899,800 = $100,427.78: $22,349.57. Surtax 20% × ($22,349.57 − $5,818) + 36% × ($22,349.57 − $7,446) = $8,671.60:
  $31,021.17; the health premium $900. Total $42,910.44; the gift's credits $391,058.50.
- Probate (`tax/estate/on.json`): the will has chequing, $100,000 after the gift plus the $58,200 RRIF payment, $158,200
  (the RRIF's $941,800 passes outside it): 1.5% × $109,000 ($108,200 over $50,000, to the next $1,000) = $1,635.
