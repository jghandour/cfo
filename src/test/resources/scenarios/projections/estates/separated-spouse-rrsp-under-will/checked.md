Checked by hand when added (2026-11-11), worked from the law before the engine ran.

Alex and Sam married, separated on 2022-06-30, not divorced. Alex's RRSP ($100,000, no growth) names no beneficiary: it
passes under the will (`passesBy` PRIMARY_WILL). Alex dies at the end of 2026, Sam (with an empty RRSP) at the end
of 2027. No other income.

- Succession Law Reform Act s. 17(3), (4)(a)(i), (5): apart since 2022-06-30, more than three years before the death,
  begun after the rule came into force; no contrary intention: the will's gift to Sam is revoked, so the RRSP isn't paid
  to Sam or transferred to Sam's RRSP. Its value is income on Alex's final return (s. 146(8.8)): $100,000, nothing in
  Sam's RRSP.
- 2026, Alex (tax/personal/2026/federal.json, on.json): federal 14% × $58,523 + 20.5% × $41,477 = $16,696.01 less 14% ×
  $16,452 = $14,392.73. Ontario 5.05% × $53,891 + 9.15% × $46,109 = $6,940.47 less 5.05% × $12,989 = $6,284.53, the
  surtax 20% × ($6,284.53 − $5,818) = $93.31: $6,377.84; the health premium $750 (the $72,000 tier's cap). $21,520.57
  together (line-rounded; the engine works the T1 exactly, docs/model/personal-tax.md, Rounding). Probate on the RRSP,
  under the primary will: 15 × 50 = $750.
- Under a designation (the RRSP's default, OUTSIDE_ESTATE) it would roll over to Sam: s. 17 revokes only the will's
  gifts, not a designation by instrument (s. 51(1)(a), 52(1)).

The engine then ran and agreed: rrspIncome $100,000 on Alex's 2026 return, personalTax $21,520.57 (the exact T1, two
cents under the line-rounded figure), probate $750, Sam's RRSP nothing. The rest recorded as run.
