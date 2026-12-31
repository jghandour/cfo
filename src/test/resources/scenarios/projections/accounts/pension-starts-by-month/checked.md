Checked by hand when added (2026-10-26): CPP and OAS starts as plan dates, in any month. Alex (born March 10, 1961)
retires October 13, 2026; no inflation or wage growth.

- CPP starts at the retirement: the month after, November 2026 (the payment on the 26th). The standard start is the
  month after 65, April 2026, so it's 7 months later: +0.7% × 7 = +4.9% (cpp/retirement-pension.json, Canada.ca's CPP
  when-to-start page), on Service Canada's $12,000 a year at 65: $1,000 × 1.049 = $1,049 a month; $2,098 in 2026 (two
  payments), $12,588 a year after.
- OAS starts on a date, June 15, 2027: the month after, July 2027 (the 29th), 15 months after April 2026: +0.6% × 15 =
  +9% (OAS Act s. 7.1(1)), on the full pension's $762.50 (reference/oas/2026.json): $831.13 a month; $4,986.78 in 2027
  (six payments), $9,973.56 in 2028.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p1.nominal.cpp.retirement`
12588 -> 12927.84; `years[year=2028].household.governmentPensions.p1.nominal.cpp.retirement` 12588 -> 12927.84.
