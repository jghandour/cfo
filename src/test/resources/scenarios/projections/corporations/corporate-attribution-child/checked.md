Checked by hand (2026-11-01), the corporate attribution rule for a minor child (ITA s. 74.4(2), (3)(a) and s. 74.5(5),
read in src/test/resources/law/): it runs only for the period after the transfer and while the child is under 18.

Alex transfers $1,000,000 of property to HoldCo on March 31, 2026 for his 10 common shares; his child, born July 1,
2008, holds HoldCo's 10 preferred shares (all of the class, so a specified shareholder as (a) reads it). HoldCo isn't a
small business corporation. Alex receives a $2,000 non-eligible dividend on his common shares on July 1. The prescribed
rate is 3% all of 2026 (`tax/prescribed-rates.json`). Alex dies at the end of 2027.

- The period: (2) counts "a period after the loan or transfer throughout which" the child is a designated person, and s.
  74.5(5)(b) makes a non-arm's-length person one only while under 18: April 1 to June 30, 2026, 91 days (the child turns
  18 on July 1).
- (d), interest at the prescribed rate on the outstanding amount ((3)(a): the $1,000,000, the shares being excluded
  consideration): $1,000,000 × 3% × 91/365 = $7,479.45.
- (f) takes off the taxable dividends on the shares received for the transfer: the $2,000 grossed up 15%, $2,300. The
  child received no dividends, so (g) is nil.
- Deemed interest $7,479.45 − $2,300 = $5,179.45. Alex's 2026 income $2,300 + $5,179.45 = $7,479.45, under the basic
  personal amounts: no tax. The dividend tax credit 9.0301% + 2.9863% of $2,300 = $207.69 + $68.68 = $276.37.
- 2027: the child is an adult all year, so no deemed interest.

Not checked by hand: 2027's tax (the gain at Alex's death).
