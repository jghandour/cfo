Checked by hand (2026-11-01), the scenario review, from the CPP Act s. 46(3.1), 53(1), 53.1, 53.2, 59.1 and Regulations
s. 78.3 (src/test/resources/law/): a post-retirement benefit earned before 65 on pay above the YAMPE.

Moved to a 2026 start (2026-11-06), a year on, and reworked from the Acts before the engine ran (the plan can't start
before the first year the tax tables are stored for, so the 2025 plan's earnings can't be the plan's): Alex (born
January 1, 1962; 65 reached February 1, 2027, s. 2(2)) took the CPP at 63, first paid February 2025 (history before the
plan), on Service Canada's estimate of $12,000 a year at 65 (2026's dollars, the plan's start), and works through 2026
at $8,500 a month, $102,000. No inflation; Alex dies December 31, 2027.

- The pension: Regulations s. 78.3, 24 months from February 2025 to January 2027 at 0.6%: 1 - 0.144 = 0.856, $856.00 a
  month, $10,272 for 2026; with no inflation the 2027 ratio is 1.000, so $10,272 again.
- The post-retirement benefit from January 2027 on 2026's contributory salary (s. 59.1(1)), each portion
  [(A x F / B) x C x D x E] / 12 to the cent, F 1, B 2026's YMPE $74,600, D 2027's MPEA ($66,600 + $68,500 + $71,300 +
  $74,600 + $74,600) / 5 = $71,120 (2027's YMPE with no wage growth is 2026's, $74,600), E the factor for a pension
  payable in January 2027, one month before the month 65 is reached: 1 - 0.006 = 0.994.
  - Base (s. 59.1(1.1)): A $74,600 (s. 53(1), the pay to the YMPE), C 0.00625: 0.00625 x 71,120 x 0.994 / 12 = $36.8194,
    $36.82.
  - First additional (s. 59.1(3)): A $74,600 (s. 53.1, no phase-in after 2023), C 0.00208: $12.2535, $12.25.
  - Second additional (s. 59.1(5)): A $85,000 - $74,600 = $10,400 (s. 53.2, the pay between the YMPE and 2026's YAMPE),
    C 0.00833: 10,400 / 74,600 x 0.00833 x 71,120 x 0.994 / 12 = $6.8413, $6.84.
  - $55.91 a month, $670.92 for 2027.

The 2026 return, its payroll and the cash are regression values, not checked here (the personal tax and payroll
calculators check theirs). Before the move, with the plan in 2025: the benefit from January 2026 on 2025's salary,
$54.37 a month ($652.44), by the same formula with 2025's YMPE $71,300, YAMPE $81,200 and 2026's MPEA $69,180.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p1.nominal.cpp.retirement`
10272 -> 10549.32.
