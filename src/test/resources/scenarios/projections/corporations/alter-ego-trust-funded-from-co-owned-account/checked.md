# An alter ego trust given a co-owned account: the settlor's half at cost, the co-owner's at fair market value

Worked from the law before the engine ran (2026-11-11). Alex and Jordan (both born January 1, 1955, both die December
31, 2027; not spouses) hold a NON_REGISTERED account half each (`ownerShare` 0.5): $100,000 at a $60,000 adjusted cost
base, each one's half $50,000 at $30,000, growing 5% a year with nothing distributed (the growth all unrealized). On
July 1, 2026 (aged 71) Alex creates an alter ego trust (Alex its only income beneficiary, Sam a capital beneficiary;
Jordan no beneficiary) and the account's holdings go to it. No other income, no expenses, inflation nil, Ontario. ITA s.
73(1), (1.01)(c)(ii), (1.02), 75(2), 104(4)(a), 248(1) "alter ego trust", read in src/test/resources/law/; s.
69(1)(b)(ii), (c) from the Act (not in the stored extract, docs/roadmap.md).

## The reading: whose transfer s. 73(1) reaches

- s. 73(1): "where ... any particular capital property of an individual ... has been transferred in circumstances to
  which subsection (1.01) applies", it "is deemed (a) to have been disposed of at that time by the individual for
  proceeds equal to ... (ii) ... the adjusted cost base to the individual of the particular property immediately before
  that time; and (b) to have been acquired at that time by the transferee for an amount equal to those proceeds."
- s. 73(1.01): "property is transferred by an individual in circumstances to which this subsection applies where it is
  transferred to ... (c) a trust created by the individual under which (ii) the individual is entitled to receive all of
  the income of the trust that arises before the individual's death and no person except the individual may, before the
  individual's death, receive or otherwise obtain the use of any of the income or capital of the trust". s. 73(1.02):
  the trust created after 1999, the individual 65 or older when it was created.
- Alex's half is Alex's capital property, transferred by Alex to a trust created by Alex: s. 73(1) applies, the half
  disposed of at Alex's adjusted cost base, $30,000, the trust's cost that. No gain on Alex's 2026 return.
- Jordan's half is Jordan's capital property, transferred by Jordan to a trust created by Alex, not "a trust created by
  the individual" who transferred it; nor to "the individual's spouse or common-law partner" ((1.01)(a): the transferee
  is the trust, and Jordan and Alex aren't spouses). s. 73(1.01) doesn't apply, so neither does s. 73(1). Jordan has
  "disposed of anything ... to any person by way of gift inter vivos" (s. 69(1)(b)(ii)): deemed to receive proceeds
  equal to its fair market value, the gain Jordan's; the trust "acquires a property by way of gift" and is deemed to
  acquire it at its fair market value (s. 69(1)(c)). The same holds for a joint partner trust's spouse: the trust is
  created by the settlor, so the spouse's own share isn't transferred to a trust the spouse created, and (1.01)(a)
  reaches a transfer to the spouse, not to a trust.
- s. 75(2): the trust holds Alex's half on condition that it may revert to Alex (Alex a capital beneficiary, (a)(i)),
  its income and gains Alex's while Alex exists and is resident in Canada; Jordan's half can't revert to Jordan, who is
  no beneficiary, so its income is the trust's. Nothing is distributed or sold before the death, so nothing turns on it
  but the death day's gain, which is the trust's either way (a s. 104(4) disposition is at the end of the day Alex dies,
  not within Alex's existence; docs/model/trusts.md).

## The transfer (July 1, 2026)

- Grown 181 days: $100,000 x 1.05^(181/365) = $102,448.96 (102,448.9638...), its cost base still $60,000. Each half
  $51,224.48 (51,224.4819) at $30,000.
- Alex's half: at cost, no gain; the trust's cost $30,000.00.
- Jordan's half: a gift at fair market value, $51,224.48 less $30,000, a $21,224.48 capital gain on Jordan's 2026 return
  (Schedule 3; $10,612.24 taxable); the trust's cost $51,224.48.
- The trust's investments: $102,448.96 at a cost of $81,224.48 (30,000 + 51,224.4819). The account leaves the household
  that day: its balance nil from July 1.

## The trust's years

- 2026: grown 184 days to the year end, x 1.05^(184/365): $105,000.00. No income (nothing distributed, nothing sold):
  its T3 nil, nothing paid out.
- 2027: grown the year, $110,250.00. At the end of December 31, 2027, Alex's death, s. 104(4)(a) deems the trust to
  dispose of its capital property at fair market value: $110,250.00 less the $81,224.48 cost, a $29,025.52 capital gain
  (29,025.5181), $14,512.76 taxable (s. 38(a)); nothing paid out of it; none of it Alex's (above).
- 2027 T3 (code 336): federal 33% x $14,512.7591 = $4,789.21 (s. 122(1)(a)); minimum tax lifted for the year of the
  death (s. 127.55(e)); Ontario 20.53% x $14,512.7591 = $2,979.47 (Taxation Act, 2007 s. 7.1(1)); total tax $7,768.68
  (the exact sum, 7,768.6800), owed after the plan.

## The deaths (December 31, 2027)

- The holdings aren't Alex's or Jordan's: no s. 70(5) disposition of them on either final return, no probate.
- The heirs' figures count the trust's investments at the last year's end less the T3 tax it still owes: $110,250.00 -
  $7,768.68 = $102,481.32 (familyShares).

Jordan's tax on the 2026 gain, and the sales tax credits and child benefits on the two returns, are their own
calculators', not worked here.

The engine agreed with every figure above (Jordan's line 12700 gain $21,224.48, Alex's nil; the trust's 2027 T3
$7,768.68 on a $29,025.52 gain; familyShares $102,481.32).
