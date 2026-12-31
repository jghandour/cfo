Hand-checked 2026-11-10, worked from the law before the engine ran: the principal residence's gain at the death of an
owner who ceased to reside in Canada (`realEstateGain`); the rest of the response, the tax on it included, is a
regression.

- Alex (born 1960-01-01, life expectancy 70) dies at the end of 2030, alone: the home is deemed sold at its value
  immediately before the death, $500,000, against its cost of $300,000 (s. 70(5)(a)): A = $200,000 (s. 40(2)(b)'s A, no
  s. 46(1) floor at these amounts).
- C, the taxation years ending after the acquisition date in which Alex owned it: the plan has no acquisition date, so
  the years it knows, 2026 to 2030: 5 (the convention, docs/model/estates.md).
- B: Alex ceased to reside in Canada on 2028-07-01 and isn't back. s. 40(2)(b)'s B counts the taxation years "for which
  the property is the taxpayer's principal residence and during which the taxpayer was resident in Canada": resident
  during 2026, 2027 and 2028 (to June 30); not at any time in 2029 or 2030. The plan designates the principal residence
  for each year owned while resident: 2026, 2027, 2028 (`designatedYears`). Resident in the year of acquisition (taken
  as so: the calculator's default, the plan's start), so B = 1 + 3 = 4 (B(i)).
- Exempt: A × B / C = $200,000 × 4 / 5 = $160,000; the gain $200,000 − $160,000 = $40,000 (`realEstateGain`), its
  taxable half $20,000 on the final return. Before the fix the whole $200,000 was exempt.
