# An alter ego trust funded from its settlor's account, the settlor a capital beneficiary: s. 75(2)

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2026) holds a
NON_REGISTERED account, $100,000 at a $60,000 adjusted cost base, earning 5% a year, all of it interest, reinvested. On
January 1, 2026 (aged 71) Alex creates an alter ego trust (Alex its only income beneficiary and a capital beneficiary,
the default; Sam, born 2010, a capital beneficiary only) and transfers it the account's holdings. No other income, no
expenses, inflation nil, Ontario. ITA s. 73(1), (1.01)(c)(ii), (1.02), 75(2), (3), 104(4)(a), (6), (13), 248(5), 248(1)
"alter ego trust", read in src/test/resources/law/.

## The transfer (January 1, 2026)

- s. 73(1.01)(c)(ii), (1.02): at the holdings' adjusted cost base, $60,000: no gain on Alex's return; the trust's cost
  $60,000 (s. 73(1)).
- s. 75(2)(a)(i): Alex is a capital beneficiary, so the trust holds the property on condition that it may revert to
  Alex; s. 75(3) excepts no alter ego trust. Its income and its taxable capital gains are Alex's "during the existence
  of the person while the person is resident in Canada".

## 2026

- The holdings earn $5,000 of interest, reinvested: value $105,000, cost base $65,000. All of it is income from the
  property (the property is all the trust holds until then), so Alex's (s. 75(2)); paid to Alex as well (s. 104(13)).
  The $5,000 reinvested is the trust's income, not the property (s. 248(5)): of the $105,000 the property is 20/21.
- December 31: the trust pays Alex the year's $5,000 (Alex alive through the day of the death, a convention), sold out
  of the holdings: proceeds $5,000, cost $5,000 x 65,000 / 105,000 = $3,095.24, a $1,904.76 gain (1,904.761904...). The
  sale takes the property and the rest by their shares (a convention): 20/21 of the gain, $1,814.06 (1,814.058956...),
  is from the disposition of the property during Alex's existence, Alex's (s. 75(2)); kept by the trust, no money with
  it. The rest, $90.70 (90.702947...), the trust's.
- At the end of December 31, the day of Alex's death, s. 104(4)(a) deems the trust to dispose of what it holds at fair
  market value: $100,000 less a cost of $61,904.76 (65,000 - 3,095.238095...), a $38,095.24 gain (38,095.238095...). The
  day has ended after the death: s. 75(2)'s "during the existence of the person" is over, so the gain is the trust's.
- 2026 T3 (code 336): interest $5,000; capital gains $40,000.00 (1,904.76 + 38,095.24), taxable $20,000; income $25,000.
  On a slip in Alex's name: other income $5,000 (box 26) and capital gains $1,814.06 (box 21), $907.03 taxable
  (907.029478...), s. 75(2)'s, so no income of the trust's: off it whole, not deducted under s. 104(6), so its (b)'s B
  (the deemed gains' taxable part, $19,047.62) takes nothing of them. Taxable income $19,092.97 (19,092.970521...):
  federal 33%, $6,300.68 (s. 122(1)(a)); Ontario 20.53%, $3,919.79; minimum tax lifted for the year of the death (s.
  127.55(e)); total tax $10,220.47 (10,220.467120...), owed after the plan.
- Alex's final return: other income $5,000 (line 13000), and the $1,814.06 capital gain (line 17600), no money with it.

## Alex's death

- The holdings aren't Alex's: no s. 70(5) disposition of them on the final return, no probate.
- The heirs' figures count the trust's investments at the year's end less the T3 tax it still owes: $100,000 -
  $10,220.47 = $89,779.53 (familyShares).

Before s. 75(2) reached an alter ego trust, and with the payouts' sale after the day's deemed disposition, the T3 taxed
the whole $40,000 gain in the trust ($10,706.00) and nothing of it was Alex's.

Alex's tax is the personal tax calculator's, not worked here.

The engine agreed with every figure above once fixed: it first sent Alex's amounts as s. 104(6) allocations, so s.
104(6)(b)'s B took them off with the deemed gains and the trust was taxed on all $25,000 ($13,382.50); the T3 now takes
s. 75(2)'s slip as no income of the trust's (`deemedIncomeOfThePerson`).
