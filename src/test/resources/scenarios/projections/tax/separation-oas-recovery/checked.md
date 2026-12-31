# separation-oas-recovery

Checked by hand 2026-11-08, worked from the Act; the engine's figures read after. Alex and Sam, both born 1956-01-01 and
on the OAS pension from 65, separate on July 1, 2026 (the union's end date). Alex is paid a $60,000 non-eligible
dividend on February 1, Sam a $110,000 one on November 1. No inflation, no other income.

The rule: Alex's spouse amount in the year they separate is on Sam's income "while married and not separated" (ITA s.
118(1)(a) C.1; Taxation Act, 2007 s. 9(3) B), which s. 118(4)(a.2) reads without s. 20(1)(ww) only, so it takes the s.
60(w) deduction of Sam's OAS recovery tax. The Act has no Part I.2 tax of a period (s. 180.2(2) is "for each taxation
year"), so the period takes the year's recovery in the proportion the OAS received in it is of the year's (the owner,
2026-11-04: s. 180.2(2) A(a)(i) caps the recovery at the OAS included, each dollar of it a dollar received;
docs/roadmap.md).

- Sam's OAS: $8,999.49 for the year (`oas/2026.json`), $4,456.08 of it paid January to June, while married.
- Sam's year: the dividend grossed up 15% (s. 82(1)(b)(i)), $126,500, with the OAS $135,499.49 of adjusted income; the
  recovery 15% × ($135,499.49 − $95,323) = $6,026.47, under the OAS (s. 180.2(2)); net income $129,473.02.
- The period's part: $6,026.47 × $4,456.08 / $8,999.49 = $2,984.00. Sam's income while married $4,456.08 − $2,984.00 =
  $1,472.08 (the dividend came after the separation).
- Alex's federal return: $69,000 of taxable dividends and $8,999.49 of OAS, $77,999.49. Tax 14% × $58,523 + 20.5% ×
  $19,476.49 = $12,185.90. Credits at 14%: the basic $16,452, the age amount $9,208 − 15% × ($77,999.49 − $46,432) =
  $4,472.88, the spouse amount $16,452 − $1,472.08 = $14,979.92: $35,904.80, $5,026.67. The dividend credit 9/13 ×
  $9,000 = $6,230.77 (s. 121). Net federal tax $928.46. Without the recovery's part the spouse amount would be
  $11,995.92 and the tax $1,346.22: $2,984.00 × 14% = $417.76 more.
- Alex's Ontario: the spouse amount $11,029 − ($1,472.08 − $1,103) = $10,659.92 (s. 9(3)), $2,984.00 × 5.05% = $150.69
  more credit than without the period's part (the engine's Ontario tax $1,585.57, from $1,736.25; the dividend credit
  22.895% of the gross-up, $2,060.55; the health premium $750 on top). Alex's total $3,264.03.
