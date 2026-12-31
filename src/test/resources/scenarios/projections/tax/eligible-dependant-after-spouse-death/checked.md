# The amount for an eligible dependant after a spouse's death on December 31

Checked by hand 2026-10-30, worked before the engine ran. Alex and Sam (both born 1970-01-01, retired, a couple) have a
child, Kid (born 2016). Alex dies on December 31, 2026, Sam on December 31, 2027. Their only income is RRSP withdrawals
paying their spending: Alex $8,000 on February 2, 2026 ($10,000 withdrawn at 20%, Reg. 103(4)), Sam $28,000 on February
2 of each year ($40,000 at 30%). No returns, no inflation.

The rule (read at laws-lois.justice.gc.ca 2026-10-30): s. 118(1)(b) is for one who "at any time in the year ... is ...
unmarried" and then supports a dependant in their home, and not for one claiming the spouse amount (s. 118(1)(a)). The
engine's day of death is the last day lived (what follows a death starts the next day), so a spouse who dies on December
31 leaves the survivor married every day of that year: in 2026 Sam may claim the spouse amount for Alex but not the
eligible dependant amount for Kid; in 2027 Sam is unmarried and claims it.

2026, Sam (tax/personal/2026/federal.json and on.json): the spouse amount on Alex's $10,000, $16,452 − $10,000 = $6,452
federally, Ontario $11,029 − ($10,000 − $1,103) = $2,132.
- Federal 14% × $40,000 − 14% × ($16,452 + $6,452) = $5,600 − $3,206.56 = $2,393.44.
- Ontario 5.05% × $40,000 − 5.05% × ($12,989 + $2,132) = $2,020 − $763.61 = $1,256.39, less the tax reduction 2 ×
  ($300 + $554 for Kid) − $1,256.39 = $451.61 (Sam's: the one alive on December 31): $804.78. The health premium $300
  + 6% × $4,000, capped at $450. No LIFT (no employment income).
- Total $3,648.22, `spouseAmountClaimed`. Had Sam been taken as widowed in 2026 (the eligible dependant amount, Kid's
  income nil: $16,452 and $11,029), the tax would have been $1,443.44, as 2027's.

2026, Alex: $10,000, under the basic personal amounts: no tax.

2027, Sam, no spouse: the eligible dependant amount for Kid (11), $16,452 federally, $11,029 in Ontario. Federal $5,600
− 14% × $32,904 = $993.44; Ontario $2,020 − 5.05% × $24,018 = $807.09, reduced to nil ($1,708 − $807.09 is more than
it); the health premium $450: $1,443.44, `spouseAmountClaimed` false.

Chequing: 2027 takes the refunds of the withholding, Alex's $2,000, Sam's 2026 $12,000 − $3,648.22 = $8,351.78 and 2027
$12,000 − $1,443.44 = $10,556.56, and the child benefits and sales tax credits ($4,600.58, not worked here): $75,508.92.

Re-checked by hand 2026-11-08, from the Act, worked after the engine ran: ITA s. 118(1)(b)(i)(A), "at any time in the
year": a spouse's death on December 31 leaves the rest of that day, a time in the year, with the survivor unmarried (the
engine had taken the day of death as the spouse's last lived, so the survivor married all that year;
MarriageInYear.widowed, and the projection's s. 122.5(3.005)(c) claimant,
SalesTaxCreditRequests.eligibleDependantClaimant, now read it so). So in 2026 Sam claims the amount for an eligible
dependant for Kid instead of the spouse amount (s. 118(4)(a): not both; Kid's income nil): $16,452 federally, $11,029 in
Ontario (s. 9(4)). Federal $5,600 − 14% × ($16,452 + $16,452) = $993.44; Ontario $2,020 − 5.05% × ($12,989 + $11,029) =
$807.09, the reduction 2 × ($300 + $554) = $1,708 taking it to nil; the health premium $450: $1,443.44 (was $3,648.22),
as the 2026-10-30 note's "had Sam been taken as widowed" found. 2027 unchanged. The refund of 2026's withholding $12,000
− $1,443.44 = $10,556.56, $2,204.78 more; and for the benefit year whose base year is 2026 the survivor now has the
eligible dependant's $445 GST/HST credit amount, not the child's $234 (the 2026-11-06 paragraph reversed): $52.75 a
quarter more, two quarters in the plan, $105.50. Net worth $2,310.28 more at the end.
