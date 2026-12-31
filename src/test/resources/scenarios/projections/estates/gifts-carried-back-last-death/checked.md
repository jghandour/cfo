Checked by hand when added (2026-12-05).

Alex, alone, is paid a $100,000 salary in each of 2026 and 2027 and dies on July 1, 2027, the plan's last year, having
given $90,000 to a charity on March 1, 2027. What this scenario pins is the carry-back of the final return's gifts to
the year before (s. 118.1(1) "total charitable gifts" (c)(i)(B)) and its refund; each year's tax before gifts (the tax
on taxable income, the non-refundable credits, Ontario's surtax and health premium) is the year's tables' and the
personal tax model's, read from the response.

- 2027, the final return: federal tax on $98,873 of taxable income, $16,464.97, less $3,356.56 of other credits leaves
  $13,108.41. The gifts' credit is 14% of the first $200 and 29% of the rest (s. 118.1(3), the 33% tier not reached), so
  the least claim whose credit takes it all is $200 + ($13,108.41 − $28) / 29% = $45,304.85 (29% × $45,104.85 =
  $13,080.41), line 34000, under its limit of all of net income ((a)(ii)). It leaves $90,000 − $45,304.85 = $44,695.15,
  all of it Alex's: with no spouse, the household's gifts are Alex's alone.
- 2026, the year before, as filed (with `diesNextYear`, no gifts): federal $16,464.97 − $3,351.23 = $13,113.74; Ontario
  $6,837.35 − $890.39 = $5,946.96, its surtax $25.79 and the health premium $750: $19,836.49 in all.
- The carry-back (`PersonalTaxPolicy.giftsCarriedBack`, YEAR_OF_DEATH_FIRST): 2026 would claim as much as its federal
  tax can use, $200 + ($13,113.74 − $28) / 29% = $45,323.23, but has only the $44,695.15 the final return left, so it
  claims them all. Federal: $28 + 29% × $44,495.15 = $12,931.59 of credit, $182.15 left. Ontario's credit follows the
  federal claim (Taxation Act, 2007 s. 9(21)): 5.05% × $200 + 11.16% × $44,495.15 = $10.10 + $4,965.66 = $4,975.76,
  leaving $971.20, under the surtax's threshold, and the $750 premium (income-based): $1,903.35. The refund is
  $19,836.49 − $1,903.35 = $17,933.14 (`giftCarryBacks.p1`: gifts $44,695.15, refund $17,933.14).
- 2026 has no minimum tax to carry on (its T691 leaves no additional tax), so the final return filed again is as filed:
  $1,651.24.
- The refund is the estate's, after the plan: the plan's last year's final return is filed after it, with the gains the
  death deems, so its gifts go back only then (`HouseholdTax.decideAfterRun`). The year's `taxRefunds` are the final
  return's own $18,552.21; `taxOwing` and `reassessedTax` are -$17,933.14; the estate's `refund`, $36,298.05, is both
  (the $18,552.21 less the $187.30 the year's own balance left owing at its end, and the $17,933.14).
