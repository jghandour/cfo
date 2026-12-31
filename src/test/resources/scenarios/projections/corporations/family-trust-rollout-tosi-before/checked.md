# A direct holder's dividends either side of a rollout, each tested on its own day's holders

Worked from the law before the engine ran (2026-11-11), but for Ontario's tax on split income (below).
family-trust-rollout-to-taxpayer's plan, with Sam already holding 5 of OpCo's 100 common shares (the trust 95) and OpCo
carrying on a business ($1,000 of business income a year). OpCo pays $5,000 of non-eligible dividends on its common
shares on June 30 and December 31, 2026; on September 30 the trust distributes all its shares to Sam. ITA s. 120.4(1),
read in src/test/resources/law/.

## Who receives each dividend

- June 30: by shares, the trust $4,750 (its T3: $5,462.50 taxable, $2,267.68 of tax), Sam $250.
- December 31: Sam holds all 100 shares, $5,000.

## Split income (s. 120.4(1))

- Each is a taxable dividend on a private corporation's shares, split income ((a)(i)) unless an excluded amount. OpCo's
  business is a related business for Sam: Alex, Sam's spouse (a source individual), is a beneficiary of the
  discretionary trust, whose interest derives its value from OpCo's shares ("related business" (c)(i)(B)), and carries
  on a business. Sam is 26: an amount from excluded shares is excluded ((g)).
- "Excluded shares" (b) asks of shares the individual owns giving 10% or more of the votes and of the value "immediately
  before" the dividend is received. On June 30 Sam owns 5 of 100 (the trust's 95 aren't Sam's): not excluded shares, so
  the $250 is split income, $287.50 grossed up. On December 31 Sam owns all 100 (from September 30): excluded shares, so
  the $5,000 is an excluded amount, not split income. Read a year at a time on December 31's holders (before this
  commit), both were excluded.
- Federal tax on split income (s. 120.4(2)): 33% x $287.50 = $94.875 less the dividend tax credit on it, 9/13 x $37.50 =
  $25.9615: $68.92, Sam's whole federal tax (the rest of the income, $5,750, under the basic personal amount).
- Ontario's tax on split income ($50.43, Sam's total tax $119.35) is the personal tax calculator's, checked in its own
  scenarios; not worked by hand here.

The engine agreed with every figure worked above.
