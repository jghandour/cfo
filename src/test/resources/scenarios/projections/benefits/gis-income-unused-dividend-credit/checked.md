Checked by hand when added (2026-10-25).

Alex (70, single, a full OAS pension of $762.50 a month) has a $10,000 non-eligible dividend from outside the plan in
2026; no inflation. The GIS from July 2027 reads 2026's income (OAS Act s. 2 "income").

- 2026's return: OAS $9,150 (oas/2026.json) + taxable dividends $11,500 = $20,650 net income. Federal tax before the
  dividend credit (tax/personal/2026/federal.json): 14% × $20,650 = $2,891 less 14% × ($16,452 basic + $9,208 age) =
  $3,592.40: none, so the federal dividend credit, 9.0301% × $11,500 = $1,038.46, is all unused.
- GIS income: $20,650 − the OAS $9,150 − 3 × $1,038.46 (s. 2 (d)) = $8,384.62 (without (d), $11,500).
- July to December 2027, single (oas/2026.json's gis, OAS Act ss. 12(5), 12.1): base $963 − half of $8,384.62 ÷ 12
  rounded down to $2 ($698 ÷ 2 = $349) = $614 a month, $3,684; top-up $175.90 − 25% × ($8,384.62 − $2,000) ÷ 12 rounded
  down to $4 ($532 × 25% = $133) = $42.90 a month, $257.40 (on $11,500 the base would have been $484 and the top-up
  none).
- 2027's return has the GIS in net income ($13,091.40, line 14600) and takes it off again (line 25000): taxable $9,150.
