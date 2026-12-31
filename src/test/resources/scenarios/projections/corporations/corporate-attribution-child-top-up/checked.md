# The corporate attribution rule less a minor child's part of a fill's top-up, directly and through a trust

Worked from the law (ITA s. 74.4(2), (3)(b), s. 104(19), s. 120.4(1), read in src/test/resources/law/) before the engine
ran with the fix (2026-11-29); the cents of the top-up were taken from the run, below. HoldCo (no business, so not a
small business corporation, (c)) owes Alex $500,000 on his shareholder loan account all of 2026 (SCHEDULED 18 months
after the year end, so repaid in 2027), one of its main purposes taken to be to benefit Kid
(`mainPurposeToBenefitDesignatedPerson`). Its 100 common shares: Alex 60, Kid 20 (Kid, born 2015, a dependant, under 18
all year: a designated person, s. 74.5(5)), the family trust 20 (Kid its only beneficiary, SHARES, all to Kid). The loan
bears no interest and Alex received no shares for it ((e), (f) nil). Alex's income target tops his 2026 taxable income
up to $20,000 with non-eligible dividends from HoldCo; he has no other income. Alex dies in 2027; only 2026 is checked.

## The rule

- (a): Kid owns 20 common shares and, by s. 248(1) "specified shareholder" (e), the trust's 20: 40% of the class, a
  specified shareholder as (a) reads it; the trust's terms don't bar Kid (s. 74.4(4) doesn't apply).
- (d): $500,000 x 3% x 365/365 = $15,000.00 (the prescribed rate 3% all of 2026).
- (g): Kid is a specified individual (s. 120.4(1)), and every dividend Kid receives on HoldCo's shares is split income
  ((a)(i); under 18, no excluded amount reaches it: no business, no inherited property): what HoldCo pays Kid directly,
  and what the trust pays Kid out of its dividend, designated (s. 104(19): "deemed to be a taxable dividend on the share
  received by" Kid). The amount included in Kid's income, the dividends grossed up 15%, comes off. A top-up is paid in
  the year as any dividend is, so it comes off whether booked or tried: the fill sizes the top-up on the year's return.

## The top-up (December 31, 2026)

Each common share is paid alike (OBCA s. 22(6)): t to Alex is t/3 to Kid and t/3 to the trust, which pays Kid t/3 that
day. Alex's taxable income: 1.15 t + ($15,000 - 2 x 1.15 t/3) = $15,000 + 1.15 t/3 = $20,000 while deemed interest is
left, so t = $13,043.48 to the cent, deemed interest $5,000.00, its own part positive.

At the cent the engine pays t = $13,043.46, the least cent reaching the target: Kid $4,347.82 directly and $4,347.82
through the trust (13,043.46 x 20/60), each grossed up $4,999.99 (the calculator includes each dividend's amount at the
cent): (g) $9,999.98, deemed interest $15,000 - $9,999.98 = $5,000.02; Alex's line 12010 $13,043.46, taxable $14,999.98,
taxable income $20,000.00 ($13,043.47 gives $20,000.01). HoldCo declares $21,739.10.

Alex's 2026 return: $20,000.00, under the basic personal amounts once the dividend tax credit is taken: federal 14% x
$20,000 = $2,800 less $2,303.28 and the credit 9/13 x $1,956.52 = $1,354.51: nil; Ontario likewise nil. No tax.

The trust's 2026 T3: $4,347.82 received and paid out to Kid, deducted (s. 104(6)): no tax. What HoldCo and the trust pay
Kid leaves the plan, warned.

## The request's cash

HoldCo's chequing holds $1,000,000: with $200,000 a first run paid no dividend at all (the $500,000 it owes Alex held
back from what it can pay), with or without the fix.

## Before the fix

The fill's trial read Kid's parts of the booked dividends alone into (g) (`DividendSplit.toOthers` from the booked
top-ups, `splitThroughTrusts` the booked trust rows), so the trial's deemed interest stayed $15,000: it paid t =
$4,347.83, and the booked year's deemed interest fell to $11,666.67, Alex's taxable income $16,666.67 against the
target's $20,000. The same shortfall with Kid's shares alone or the trust's alone ($18,333.33 each).
