# A family trust keeps $50,000 of non-eligible dividends

Worked from the law before the engine ran (2026-11-11). Alex's family trust (an inter vivos trust, created January 1,
2026, Alex and Sam its beneficiaries) holds all of OpCo's common shares; OpCo pays it a $50,000 non-eligible dividend on
December 31, 2026. Nothing is paid out to the beneficiaries (slice 2: everything kept), so s. 104(6) deducts nothing.
The plan runs 2026 and 2027 (Alex, born 1970, lives to 57). Ontario.

## 2026 T3

- Taxable dividend (s. 82(1)(a)(i)) $50,000; gross-up (s. 82(1)(b)(i)(B), after 2018: 15%) $7,500. Income (s. 3) and
  taxable income $57,500.00. On the T3: actual dividends (line 3) and total income (line 13, before the gross-up)
  $50,000.00, gross-up (line 31) $7,500.00, net income (line 32) and taxable income (line 45) $57,500.00 (the form's
  order corrected once the engine's lines were read; no figure moved).
- Federal tax: a trust other than a graduated rate estate pays the highest individual percentage on its amount taxable
  (s. 122(1)(a)): 33% (s. 117(2)(e)) x $57,500 = $18,975.00 (Schedule 11 line 11080). Dividend tax credit (s.
  121(a)(ii), 9/13 of the s. 82(1)(b)(i) amount): $7,500 x 9/13 = $5,192.3077 (line 11110, $5,192.31). Federal tax
  (line 47) $13,782.6923, $13,782.69.
- Minimum tax (s. 127.5 applies: not a graduated rate estate, s. 127.55(f)). Adjusted taxable income (s. 127.52(1)(f):
  no gross-up) $50,000.00; minimum amount (s. 127.51, no exemption for a trust, 20.5%) $10,250.00, under the regular
  tax, so none payable and no additional taxes (s. 120.2(3): nil, the tax before the s. 126 credit exceeds the minimum
  amount); nothing to carry over.
- Ontario: Taxation Act, 2007 s. 7.1(1)(a), the top marginal tax rate (s. 3(1), 20.53%) on the tax base: $57,500 x
  20.53% = $11,804.75 (T3ON line 13401). Surtax nil (s. 16(5): a trust s. 7.1(1) applies to). Dividend tax credit (s.
  19.1(a.3), a year ending before 2027: 22.895% of the s. 82(1)(b)(i) amount): $7,500 x 22.895% = $1,717.125 (line 37,
  $1,717.13). Ontario tax (line 13460) $10,087.625, $10,087.63.
- Total tax payable (line 50) $13,782.6923 + $10,087.625 = $23,870.3173, $23,870.32.
- Balance-due day (s. 248(1) "balance-due day" (a)(ii), 90 days after the year end): March 31, 2027 (a Wednesday).
- The trust's cash at the end of 2026: $50,000.00; nothing paid yet.

## 2027 T3

- No income: every line nil; nothing carried from 2026 (no losses, gifts or minimum tax carryover).
- Tax paid in the year: 2026's $23,870.32 on March 31, 2027.
- Balance-due day: 90 days after December 31, 2027, March 30, 2028 (2028 a leap year; a Thursday).
- Cash at the end of 2027: $50,000 - $23,870.3173 = $26,129.6827, $26,129.68.

## Elsewhere

- OpCo: the dividend leaves its cash ($60,000 to $10,000); no dividend refund (no RDTOH). Its dividends paid are
  `toPeople` (a trust is an individual, s. 104(2)), not to corporations.
- The household: nothing from the trust (nothing paid out). No DEPENDANT_DIVIDENDS warning: the dividend is the trust's.

The engine agreed with every figure above.

## 2026-11-11: the trust's tax in the plan's flows

Each year's flows and the plan's totals now carry `trustTax`, the year's T3 line 50, in their total tax (the lifetime
tax goal's): 2026 $23,870.32 (above), 2027 nil; the totals $23,870.32. No other figure moved.

## 2026-11-11: the allocation

The trust's allocation, now a field of its own (EQUAL by default), is KEEP here, so everything is kept as above. No
figure moved.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $10,000.00 (the trust's part of the wind-up payout), toHeirs $15,261.50 up by it; no other figure
moves.

## 2026-11-11: the trust's cash and investments in the heirs' figures

At the end of the plan the heirs' figures count what the trust holds for the family, untaxed at the death as its shares
are: its cash $26,129.68 and investments $0.00 at the last year's end, less the T3 tax it still owes, $0.00
(docs/model/trusts.md). familyShares $10,000.00 to $36,129.68, toHeirs $15,261.50 to $41,391.18 (real the same, the
plan's inflation nil). No other figure moved.
