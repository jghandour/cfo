Checked by hand (2026-11-12), worked from the law before the engine ran: a dividend on a transfer's class paid before
the transfer (ITA s. 74.4(2)(f), read in src/test/resources/law/).

Alex holds 10 common shares of HoldCo and its 10 "frozen" preferred shares, the shares he receives for $100,000 of
property transferred to it on July 1, 2026 (the plan's holdings are entered as at January 1); Sam, Alex's spouse (a
designated person, s. 74.5(5)), holds the other 10 common shares, a specified shareholder (s. 248(1)). HoldCo pays a
$1,000 non-eligible dividend on the frozen shares on March 1, 2026 and another on October 1, 2026. No returns or
inflation; the prescribed rate is 3% in 2026 and after (`tax/prescribed-rates.json`).

- (d), from the day after the transfer, July 2 to December 31, 2026, 183 days: $100,000 x 3% x 183/365 = $1,504.11.
- (f) takes off the dividends received "in the year ... on shares that were received from the corporation as
  consideration for the transfer ... that were excluded consideration at the time the dividends were received": the
  October 1 dividend, on the 10 shares received for it, grossed up 15%, $1,150. On March 1 no share was yet received for
  a transfer not yet made, so that dividend isn't (f)'s, though it's of the same class and in the year. (Before the fix
  the engine counted it too: (f) $2,300, deemed interest nil.)
- Deemed interest $1,504.11 - $1,150 = $354.11 (line 12100). Alex's 2026 income: $2,300 of grossed-up dividends plus
  $354.11; no tax.
- 2027 has no dividends: the year's $3,000.
