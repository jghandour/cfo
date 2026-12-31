Checked by hand when added (2026-11-11), worked from the law before the engine ran: the child benefits and sales tax
credits of a benefit year whose base year is reworked after its July. Read: ITA s. 122.61(1), (5), s. 122.5(3), (3.005),
s. 160.1(1); Taxation Act, 2007 s. 104(4), (5), (8), (9), s. 103.8(3), s. 103.15.

superficial-loss-reworked (its checked.md has the losses, the reworks and the tax), with Jordan, Alex's child, born
January 1, 2020, living with Alex alone. 2026's net income: $59,435 as filed; the rework known at 2026's end (HoldCo's
purchase) makes it $60,435, so July 2027 is paid on that; the one known at 2027's end (the TFSA's purchase) $61,935. No
inflation, so the July 2027 and July 2028 years have benefits/child/2026 and benefits/credit/2026's amounts (ratio 0).
What the child changes on the returns (the amount for an eligible dependant) and so the withholding's refunds is the
personal tax calculator's, not worked here.

- Canada child benefit, one child 6 to 17, between the thresholds: $6,883 − 7% × (income − $38,237). On $60,435:
  $5,329.14 a year, $444.095 a month; July to December 2027: $2,664.57. On $61,935: $5,224.14, $435.345 a month.
  Ontario's child benefit: $1,760 − 8% × (income − $26,865), nil on either; no disability benefit.
- The rework known at 2027's end redetermines July to December 2027 (s. 160.1(1)): 6 × ($444.095 − $435.345) = $52.50
  overpaid, Ontario's nil either way.
- The GST/HST credit, a single parent with one qualified dependant for whom the amount for an eligible dependant is
  deductible: $445 + $445 ((c)) + $234 ((e)) = $1,124 − 5% × (income − $46,432). On $60,435: $423.85, a quarter
  $105.9625, July and October 2027 $211.93; on $61,935: $348.85, $87.2125 a quarter: $37.50 overpaid. Ontario's sales
  tax credit, $378 for Alex and for Jordan less 4% over $36,309: nil on either.
- So the reassessment owes $90.00 of benefits besides the $444.75 of tax, with the 2027 balance settled in 2028 (a
  convention: docs/model/sales-tax-credits.md).
- 2028: January to June on $61,935: the child benefit $2,612.07, the credit's January and April quarters $174.43; July
  to December on 2027's $59,435 as filed: $5,399.14 a year, $2,699.57, and $1,124 − $650.15 = $473.85, two quarters
  $236.93. The year: $5,311.64 and $411.35.

The engine agreed.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.childBenefits.p1.nominal.canadaChildBenefit`
2664.57 -> 2788.86; `years[year=2028].household.childBenefits.p1.nominal.canadaChildBenefit` 5311.64 -> 5560.22.
