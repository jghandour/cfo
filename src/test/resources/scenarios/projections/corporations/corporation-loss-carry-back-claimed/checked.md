Checked by hand when added (2026-11-08), worked from the Act before the engine ran (src/test/resources/law/): ITA s.
111(1)(a) (the non-capital losses "such portion as the corporation may claim"), s. 20(12) (foreign tax deducted "such
amount as the taxpayer claims"), s. 126(1)(b), s. 129(4) "non-eligible refundable dividend tax on hand" (a)(i) to (iii),
(c) and (d). The s. 20(12) amount follows the calculator's convention (docs/model/corporate-tax.md): the foreign tax the
credits can't use, unless deducting it raises Part I tax.

HoldCo (Alex's) holds a $200,000 fund paying 1% interest and 5% foreign income, 0.75% withheld abroad (15%), all
reinvested, and $60,000 of cash at 0%. In 2027 it pays $40,000 of investment counsel, deductible from its investment
income. No inflation; Alex dies at the end of 2028.

- 2026 as filed: interest $2,000, foreign income $10,000, $1,500 withheld; net, aggregate investment and taxable income
  $12,000. Federal 38% $4,560 − abatement 10% $1,200 + s. 123.3 10⅔% $1,280 = $4,640 otherwise payable; the credit is
  the lesser of $1,500 and $4,640 × 10,000/12,000 = $3,866.67: $1,500, so the federal tax is $3,140. Ontario 11.5%
  $1,380, nothing left to credit. $4,520. The NERDTOH adds the least of (i) 30⅔% × $12,000 − ($1,500 − 8% × $10,000) =
  $2,980.00, (ii) 30⅔% × ($12,000 − 100/38⅔ × $1,500) = $2,490.34 and (iii) $3,140: $2,490.34.
- 2027: a non-capital loss of $28,985.90 (the engine's: the fund's income on what it held through the year, less the
  counsel and the foreign tax deducted), carried back to 2026, the only year before that was filed.
- Tried with the whole loss, 2026's taxable income goes to nil, so no credit is used and the $1,500 is deducted under s.
  20(12): its net income is $10,500, and that is what it deducts. The claim is $10,500.
- 2026 reassessed on that claim: before s. 20(12), taxable income $12,000 − $10,500 = $1,500; federal $570 − $150 +
  $160 = $580, credit the lesser of $1,500, $580 × 10,000/12,000 = $483.33 and $580; Ontario $172.50, its credit the
  same (s. 20(12) leaves $1,500 − $483.33 − $172.50 = $844.17 unused). With $844.17 deducted: foreign income $9,155.83
  (tax $655.83), net income $11,155.83, taxable income $655.83; federal 38% $249.22 − $65.58 + 10⅔% $69.96 = $253.59,
  credit $253.59 × 9,155.83/11,155.83 = $208.13, federal tax $45.46; Ontario's $75.42 all credited. The deduction raises
  no tax ($45.46 against $96.67), so it stands. NERDTOH: (i) 30⅔% × $11,155.83 = $3,421.12 (B nil: $208.13 is under 8%
  of $9,155.83), (ii) 30⅔% × ($655.83 − 100/38⅔ × $208.13) = $36.06, (iii) $45.46: $36.06.
- So the 2027 row's refund is $4,520 − $45.46 = $4,474.54 (`lossCarryBack.refund`), its NERDTOH opens at $2,490.34 and
  closes $2,454.29 lower at $36.06 (`lossCarryBackReductions`; (c), the year before's as reassessed), and 2028 opens
  with $36.06 and adds none (the rest of the loss, $18,485.90, takes all its taxable income).
- Before this check the trial on the whole loss was booked while only its $10,500 was carried back: the refund was
  $4,520.00 and 2027 closed with no NERDTOH, where the return as claimed leaves $36.06. HoldCo's net assets at the end
  were $45.46 more ($253,132.14); this check has $253,086.68, and Alex's final return $2.03 less tax on the shares. The
  figures after 2027 (the shares at death) are the engine's.
