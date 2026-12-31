Checked by hand when added (2026-11-08), worked from ITA s. 120.4 before the engine ran.

Alex (46 in 2026) and Sam (41), spouses, each hold one voting common share of OpCo, which carries on a business; 90% or
more of its business income is from services (`excludedSharesFacts`). Sam works in it 10 hours a week on average in 2026
and 25 in 2027 (`hoursWorked`), and receives a $10,000 non-eligible dividend each December, $11,500 taxable.

- Related business (s. 120.4(1) "related business" (c)): Alex, Sam's spouse, is related to Sam (s. 251(2)(a), (6)(b))
  and resident in Canada, so a source individual; his share is 50% of OpCo's shares' value, 0.1A ≤ B. So "excluded
  amount" (e)(i) never applies.
- Excluded shares ("excluded shares"): Sam is 24 or older before each year and holds 50% of the votes and value ((b)),
  but OpCo fails (a)(i), its services income being 90% or more: not excluded shares, (g)(i) doesn't apply. (Without the
  facts, or with `servicesIncome` false, these shares would be excluded: the dividend would be free both years.)
- Spouse: Alex hasn't attained 64 before either year, so (1.1)(c)(i) doesn't apply.
- 2026: 10 hours is less than the 20 of s. 120.4(1.1)(a), and the plan gives no earlier year: not an excluded business
  ("excluded business" (a), (b)), so (e)(ii) doesn't apply. The dividend is split income, taxed at the top rates less
  the dividend tax credit (tax/personal/2026/federal.json and on.json; Taxation Act, 2007 (Ontario) s. 12.1(2), 19.1):
  federal 33% × $11,500 − 9.0301% × $11,500 = $3,795 − $1,038.46 = $2,756.54; Ontario 20.53% × $11,500 − 2.9863% ×
  $11,500 = $2,360.95 − $343.42 = $2,017.52: $4,774.07, with a TOSI warning.
- 2027: 25 hours is 20 or more (s. 120.4(1.1)(a)): Sam is actively engaged on a regular, continuous and substantial
  basis in the year, an excluded business ("excluded business" (a)), and Sam attained 17 before the year, so the
  dividend is an excluded amount ((e)(ii)): ordinary income, beside the gains on both holdings of OpCo at the deaths the
  plan ends with.
