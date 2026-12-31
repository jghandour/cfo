Checked by hand (2026-11-01), the corporate attribution rule less a spouse's split income (ITA s. 74.4(2)(d), (f) and
(g), read in src/test/resources/law/).

Alex (50, active in HoldCo's business) transferred $1,000,000 of property to HoldCo on November 13, 2025 for its 10
common shares; Sam, his spouse (a designated person, s. 74.5(5)), holds its 10 preferred shares and isn't active. HoldCo
($50,000 of business income, $20,000 of GRIP) isn't a small business corporation. It pays Alex a $10,000 eligible
dividend each July 1 and Sam a $5,000 eligible dividend on July 1, 2026. The prescribed rate is 3% all of 2026 and 2027
(`tax/prescribed-rates.json`).

- 2026, (d): $1,000,000 × 3% × 365/365 = $30,000. (f): Alex's dividends on the transfer's shares, $10,000 grossed up
  38%, $13,800. (g): Sam is a specified individual and her dividend is split income (she isn't active, isn't declared
  `tosiExcluded`, and Alex isn't 65), $5,000 grossed up, $6,900. Deemed interest $30,000 − $13,800 − $6,900 = $9,300.
- Alex's 2026 return: $13,800 + $9,300 = $23,100. Federal 14% × ($23,100 − $16,452) = $930.72, less the dividend tax
  credit 15.0198% × $13,800 = $2,072.73: nil. Ontario 5.05% × ($23,100 − $12,989) = $510.61, less 10% × $13,800 =
  $1,380: nil. The health premium 6% × ($23,100 − $20,000) = $186. Total $186.
- Sam's split income tax: federal 33% × $6,900 = $2,277 less the credit $1,036.37 = $1,240.63; Ontario's top rate with
  its surtax, 20.53% × $6,900 = $1,416.57, less 10% × $6,900 = $690: $726.57. $1,967.20.
- 2027, (d) $30,000 less (f) $13,800 (Sam has no dividend): $16,200.

Not checked by hand: HoldCo's tax, and 2027's returns (both die that year).
