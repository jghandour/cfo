# The spouse amount in the year a couple separates

Checked by hand 2026-10-30, worked before the engine ran. Alex and Sam (both born 1966-01-01, retired, both die at the
end of 2026) are married until they separate on July 1, 2026. Their only income is RRSP withdrawals paying their
spending: Alex $42,000 on February 2 (30% withheld over $15,000, Reg. 103(4): $60,000 withdrawn), Sam $4,500 on March 2
($5,000 at 10%) and $8,000 on September 1 ($10,000 at 20%). No returns, no inflation.

The rule (read at laws-lois.justice.gc.ca 2026-10-30): s. 118(1)(a) gives the spouse amount to one who "at any time in
the year is a married person ... and is not living separate and apart", C.1 being, for a couple "living separate and
apart at the end of the year because of a breakdown", "the spouse's ... income for the year while married to ... the
individual and not so separated". Ontario's s. 9(3) the same (Taxation Act, 2007). Sam's income while married is the
$5,000 of March; Alex's is his $60,000.

2026, Alex (tax/personal/2026/federal.json and on.json):
- Federal: 14% × $58,523 + 20.5% × $1,477 = $8,496.01; credits 14% × ($16,452 + the spouse amount $16,452 − $5,000 =
  $11,452) = $3,906.56: $4,589.45 (the top-up credit nil: its credits are under 14% × $58,523).
- Ontario: 5.05% × $53,891 + 9.15% × $6,109 = $3,280.47; credits 5.05% × ($12,989 + $11,029 − ($5,000 − $1,103) =
  $7,132) = $1,016.11: $2,264.36, under the surtax's $5,818, past the reduction, no LIFT (5% × ($60,000 − $32,500) is
  its $875). The health premium $450 + 25% × $12,000, capped at $600.
- Total $7,453.81, `spouseAmountClaimed`. Without the claim (as the engine had it) $1,603.28 + $360.17 more.

2026, Sam: $15,000, under the basic personal amounts (federal nil; Ontario 5.05% × ($15,000 − $12,989) = $101.56,
reduced to nil by the $300 × 2 reduction), no health premium under $20,000. The spouse amount for Alex is nil ($60,000
while married), so Sam claims none.

Chequing: $50,000 and the withheld tax refunded on the final returns: Alex $18,000 − $7,453.81 = $10,546.19, Sam $500
+ $2,000 = $2,500: $63,046.19.
