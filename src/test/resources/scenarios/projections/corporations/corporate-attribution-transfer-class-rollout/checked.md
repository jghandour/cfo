# A transfer's class dividends after a rollout adds to the transferor's shares of the class

Worked from the law before the engine ran (2026-11-12). ITA s. 74.4(2)(d), (f), 74.5(5), 82(1), 107(2), read in
src/test/resources/law/.

Alex transferred $100,000 of property to OpCo on December 31, 2025 for 10 of its preferred shares. The family trust
(Alex its only beneficiary) holds 10 more preferred and rolls them out to Alex on July 1, 2026 (s. 107(2)); Sam, Alex's
spouse (a designated person, s. 74.5(5)(a)), holds all 100 common, a specified shareholder. OpCo, not a small business
corporation, pays $1,000 non-eligible dividends on the preferred on March 1 and October 1, 2026. The prescribed rate is
3% all of 2026 and 2027 (`tax/prescribed-rates.json`).

- (d), 2026: $100,000 × 3% × 365/365 = $3,000.
- (f) takes off the taxable dividends Alex received "on shares that were received from the corporation as consideration
  for the transfer": March 1, Alex holds 10 of the 20 preferred, $500, all on the transfer's 10; October 1, Alex holds
  20 (the trust's 10 rolled out to them aren't the transfer's), $1,000, half on the transfer's shares, $500. $1,000,
  grossed up 15% (s. 82(1)(b)): $1,150. What the trust receives in March isn't Alex's dividend on the shares (s. 104(19)
  would deem it one on the trust's share).
- Deemed interest $3,000 − $1,150 = $1,850 (line 12100). (Fixing the part on the transfer's day, all of Alex's class
  dividends, as the engine did: $1,500 grossed up $1,725, $1,275.)
- 2027 has no dividends: $3,000.

OpCo starts with $3,000 of cash. A first run with $2,000 paid only $990 in October (the engine matched the law on that:
$1,855.75), and the cash was raised so the dividends are those above; the engine then matched $1,850.

Not checked by hand: the trust's year and Alex's returns (only the deemed interest is checked).
