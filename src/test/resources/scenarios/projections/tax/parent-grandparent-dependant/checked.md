Checked by hand from the statutes and 2026 reference tables before running the engine:

Household: Alex (`p1`, born 1976-01-01) and Sam (`p2`, born 1976-01-01), married, supporting Alex's infirm parent Pat
(`pat`, `PARENT_OR_GRANDPARENT`, `descendantIds: ["p1"]`, born 1946-01-01, `lifeExpectancy: 80`, `infirm: true`,
`disabilityTaxCredit: true`). Assumptions: zero inflation and zero returns. Alex transfers `$70,000` net each year from
`rrsp` (`$100,000` gross after 30% withholding -> `$30,000` withheld, `$70,000` deposited to `chequing`); `$5,000`
medical expense paid for Pat on 2026-06-01; `p1` and `p2` die 2027-12-31 (`lifeExpectancy: 51`).

- Non-child benefit exclusions (2026 and 2027):

  - `childBenefits`: none (`0` / omitted), even though Pat has `disabilityTaxCredit: true` (ITA s. 122.6 applies only to
    qualified dependants who are children under 18).
  - `salesTaxCredits`: `PARENT_OR_GRANDPARENT` is excluded from GSTC/OSTC (ITA s. 122.5(1), Taxation Act, 2007 s.
    103.5); 2026 base year income `$100,000` gives `$0` in benefit year 2027 as well.
- 2026 (Pat alive at age 80):

  - Gross federal tax on `$100,000`: `$58,523 × 14% + $41,477 × 20.5% = $8,193.22 + $8,502.79 = $16,696.01`
    (`$16,696.005` rounded half-up).
  - Federal credit base (`2026/federal.json`): BPA `$16,452` + spouse `$16,452` + caregiver adult (line 30450, ITA s.
    118(1)(d)) `$8,773` + dependant DTC transfer (line 31800, ITA s. 118.3(2)) `$10,341` + medical expenses for other
    dependant (line 33199, ITA s. 118.2(1): `$5,000 − min($2,890, 3% × $0)`) `$5,000` = `$57,018.00` (`<= $58,523`, so
    top-up credit is `$0`).
  - Federal credits at 14%: `$57,018 × 14% = $7,982.52` -> Net federal tax `$16,696.01 − $7,982.52 = $8,713.49`.
  - Gross Ontario tax on `$100,000` (`2026/on.json`): `$53,891 × 5.05% + $46,109 × 9.15% = $2,721.4955 + $4,218.9735 =
    $6,940.47`.
  - Ontario credit base: BPA `$12,989` + spouse `$11,029` + caregiver (ON58185, s. 9(6.1)) `$6,122` + dependant DTC
    (ON58480, s. 9(13)) `$10,494` + medical for Pat (ON58729, s. 9(20), `$5,000 <= $15,846` cap) `$5,000` =
    `$45,634.00`.
  - Ontario credits at 5.05%: `$45,634 × 5.05% = $2,304.52` (`$2,304.517`) -> Basic Ontario tax `$6,940.47 − $2,304.52 =
    $4,635.95` (`< $5,818`, so surtax `$0`).
  - Ontario Health Premium: `$750.00` (`$72,000–$200,000` tier cap) -> Total Ontario tax `$5,385.95`.
  - Total 2026 personal tax: `$8,713.49 + $5,385.95 = $14,099.44`; `$30,000` withheld leaves `$15,900.56` refunded in
    2027 (`chequing` ends 2026 at `$100,000 + $70,000 − $5,000 = $165,000.00`).
- 2027 (after Pat's `lifeExpectancy: 80` ending in 2026):

  - `pat` is omitted from `years[1].ages` and `summary.milestones` (`END_OF_PLAN`).
  - No caregiver (`$0`), no DTC transfer (`$0`), no medical expenses (`$0`).
  - Federal credits: `($16,452 + $16,452) × 14% = $4,606.56` -> Net federal tax `$16,696.01 − $4,606.56 = $12,089.45`
    (`+$3,375.96` vs 2026).
  - Ontario credits: `($12,989 + $11,029) × 5.05% = $1,212.91` (`$1,212.909`) -> Basic Ontario tax `$6,940.47 −
    $1,212.91 = $5,727.56` (`< $5,818`, surtax `$0`) + `$750.00` OHP = `$6,477.56` (`+$1,091.61` vs 2026).
  - Total 2027 personal tax: `$12,089.45 + $6,477.56 = $18,567.01`; `$30,000` withheld leaves `$11,432.99` final-return
    refund (`estates[0].refund`, `chequing` ends 2027 at `$165,000 + $70,000 + $15,900.56 + $11,432.99 = $262,333.55`;
    `primaryWill` `$250,900.56`).

2026-12-11, s. 118.2(1)'s (B − C) + D floored only as a whole (s. 257; Ontario's s. 9(20) the same), worked again from
the request before the engine ran: Alex pays Pat's $5,000 and none of her own, so B is nil and C, the lesser of $2,890
and 3% × $100,000, $2,890, still comes off D: line 33200 $5,000 − $2,890 = $2,110.00, not $5,000. Ontario: FF the lesser
of $2,940 and $3,000, $2,940: $2,060.00. 2026: federal credit base $54,128.00, at 14% $7,577.92, net federal tax
$9,118.09; Ontario credit base $42,694.00, at 5.05% $2,156.05 ($2,156.047), basic Ontario tax $4,784.42 (under $5,818,
no surtax), with the $750.00 premium $5,534.42; total $14,652.51 (+$553.07), refunded in 2027 $15,347.49. 2027's tax is
unchanged; `chequing` ends 2027 at $261,780.48 and `primaryWill` is $250,347.49, each $553.07 less; the Estate
Administration Tax on $262,000 (the estate rounded up to the $1,000) over $50,000 at 1.5% is $3,180 (was $3,195),
`afterTaxEstate` $258,600.48. T691's credits allowed follow the credits. The engine agrees.
