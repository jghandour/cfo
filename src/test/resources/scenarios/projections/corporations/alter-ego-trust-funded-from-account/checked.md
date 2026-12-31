# An alter ego trust funded from its settlor's account during the plan

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2027) holds a
NON_REGISTERED account, $100,000 at a $60,000 adjusted cost base, growing 5% a year with nothing distributed (the growth
all unrealized). On July 1, 2026 (aged 71) Alex creates an alter ego trust (Alex its only income beneficiary, Sam a
capital beneficiary) and transfers it the account's holdings. No other income, no expenses, inflation nil. ITA s. 73(1),
(1.01)(c)(ii), (1.02), 70(5), 104(4)(a), 248(1) "alter ego trust", read in src/test/resources/law/.

## The transfer (July 1, 2026)

- Grown 181 days: $100,000 x 1.05^(181/365) = $102,448.96 (102,448.9638...), its cost base still $60,000.
- s. 73(1.01)(c)(ii): a trust created by Alex under which Alex alone is entitled to its income before the death and no
  one else may use its income or capital; (1.02): created after 1999, Alex 65 or older then. So s. 73(1) deems the
  holdings disposed of at their adjusted cost base, $60,000, and acquired by the trust at it: no gain on Alex's 2026
  return; the trust's cost $60,000.
- The account leaves the household that day: its balance nil from July 1 (the year's moved out $102,448.96).

## The trust's years

- 2026: grown 184 days to the year end, x 1.05^(184/365): $105,000.00. No income (nothing distributed, nothing sold):
  its T3 nil, nothing paid out.
- 2027: grown the year, $110,250.00. At the end of December 31, 2027, Alex's death, s. 104(4)(a) deems the trust to
  dispose of its capital property at fair market value: $110,250.00 less the $60,000 cost, a $50,250.00 capital gain,
  $25,125.00 taxable (s. 38(a)); nothing paid out of it.
- 2027 T3 (code 336): federal 33% x $25,125 = $8,291.25 (s. 122(1)(a)); minimum tax lifted for the year of the death (s.
  127.55(e)); Ontario 20.53% x $25,125 = $5,158.1625; total tax $13,449.41 (the exact sum written), owed after the plan.

## Alex's death

- The holdings aren't Alex's: no s. 70(5) disposition of them on the final return (without the trust it would have taxed
  the same $50,250 gain there), no probate.
- The heirs' figures count the trust's investments at the last year's end less the T3 tax it still owes: $110,250.00 -
  $13,449.41 = $96,800.59 (familyShares).

The engine agreed with every figure above. The sales tax credits and child benefits on 2026's nil income ($940.00 and
$4,321.50, paid in 2027 into the chequing account, toHeirs $102,062.09 with them) are their own calculators', not worked
here.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.childBenefits.p1.nominal.total` 4321.5 ->
4429.5.
