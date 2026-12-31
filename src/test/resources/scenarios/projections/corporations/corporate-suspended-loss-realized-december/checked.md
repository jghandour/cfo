Checked by hand when added (2026-10-30), against ITA s. 40(3.3), (3.4) (read at Justice Laws): a loss deemed nil
((3.4)(a)) is "deemed to be a loss of the transferor from a disposition of the particular property at the time that is
immediately before the first time, after the disposition, at which a 30-day period begins throughout which neither the
transferor nor a person affiliated with the transferor owns" it ((3.4)(b)(i)); and s. 83(2)(a), s. 89(1) "capital
dividend account" (a) for the CDA immediately before a dividend.

HoldCo (Alex's) holds XEQT worth $10,000 at a cost of $14,000 in account A, a fund worth $10,000 at no cost in C, and
$50,000 of cash. No returns, no loss harvesting. Alex dies at the end of 2028.

- 2026: March 1 sells all its XEQT ($10,000 at $14,000, a $4,000 loss); March 15 buys $10,000 back into A, held to the
  period's end: the whole loss is deemed nil and suspended (s. 40(3.4)(a)). No gains, no tax. Its new XEQT costs
  $10,000. Cash $50,000 ($40,000 chequing, $10,000 savings).
- 2027: December 1 sells the fund, a $10,000 gain (the CDA's gains part $5,000); December 15 sells all its XEQT, $10,000
  at $10,000, no gain or loss, and holds none through January 14, 2028: the 30-day period begins with the sale, so the
  $4,000 is realized on December 15, 2027 ((3.4)(b)(i)), the CDA's gains part ½ × ($10,000 − $4,000) = $3,000. December
  20 declares a $4,000 capital dividend to Alex: $1,000 past the $3,000 CDA, elected a separate taxable dividend (s.
  184(3); CAPITAL_DIVIDENDS_ELECTED_TAXABLE $1,000): Alex receives $3,000 capital and $1,000 non-eligible.
- 2027's return as it stands (reworked in January 2028, once the period's end is known): $6,000 of net gains, $3,000
  taxable; federal 38⅔% × $3,000 = $1,160, Ontario 11.5% $345: $1,505; RDTOH 30⅔% × $3,000 = $920, the refund 38⅓% ×
  $1,000 = $383.33 (NERDTOH closing $536.67): net tax $1,121.67; CDA $3,000 added and $3,000 paid, closing nil.
- As filed (January's trades not yet known, the loss still suspended): $10,000 of gains, $5,000 taxable, $2,508.33, less
  the same $383.33 refund (the dividend as elected): $2,125.00, the year's `corporateTax`. 2028's `reassessedTax` is
  $1,121.67 − $2,125.00 = −$1,003.33.
- Cash: 2027 $50,000 + $10,000 + $10,000 − $4,000 = $66,000; 2028 $66,000 − $2,125.00 (2027's balance as filed) +
  $1,003.33 (the reassessment) = $64,878.33.

Before this check the loss was lost: 2027's own run can't see the period's end, 2028's found the December day but
counted the loss neither as realized in 2028 nor as still suspended, and 2027 wasn't reworked because it had no loss of
its own. The engine gave 2027 $5,000 taxable, $2,508.33, the CDA $5,000 and no election (run, 2026-10-30). Alex's estate
at the end of 2028 isn't worked here.
