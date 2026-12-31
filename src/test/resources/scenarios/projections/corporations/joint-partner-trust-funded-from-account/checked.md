# A joint partner trust funded from the settlor's account: s. 74.3(1)(a) on the spouse's payouts

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2026) and Sam
(born January 1, 1956, dies December 31, 2027), spouses since 2000. Alex holds a NON_REGISTERED account, $100,000 at a
$100,000 adjusted cost base, earning 5% a year, all of it interest, reinvested. On January 1, 2026 Alex (71) creates a
joint spousal or common-law partner trust and gives it the account's holdings; Alex and Sam have the income interest,
Sam alone the capital interest (Alex `capital: false`, so s. 75(2)(a)(i) doesn't reach the property: it can't revert to
Alex). EQUAL allocation. Inflation nil, Ontario. ITA s. 73(1.01), (1.02), 74.1(1), 74.3(1)(a), 74.5(5), 104(4)(a), (6),
(13), 248(1) "joint spousal or common-law partner trust", read in src/test/resources/law/.

## The transfer (January 1, 2026)

- s. 73(1.01)(c)(iii) and (1.02)(b)(i): at its cost, $100,000, no gain on Alex's return; the trust's cost $100,000.
- Alex has transferred property to a trust in which Sam, Alex's spouse, a designated person (s. 74.5(5)(a)), is
  beneficially interested: s. 74.3(1)(a) for s. 74.1(1), Sam's income from the property the lesser of (i) Sam's payouts
  (s. 12(1)(m)) and (ii) Sam's (i)'s share of (B), Sam's alone (Sam the only designated person), of the trust's income
  from the property before s. 104(6), so all of (ii).

## 2026

- The holdings earn $5,000 of interest, reinvested ($105,000, at cost), all of it income from the property (the property
  is all the trust holds until then; after, 20/21 of it, the convention docs/model/trusts.md names).
- December 31: Alex and Sam are paid $2,500 each (EQUAL), sold out at cost: $100,000 left. Alex is paid the day of the
  death, the last lived.
- s. 74.3(1)(a): Sam's (i) $2,500; (ii) $5,000. The lesser, $2,500, is Sam's income from the property; s. 74.1(1): it
  relates to a period throughout which Alex is resident in Canada and Sam is Alex's spouse (all of 2026, the death
  ending it on December 31, the day of the payout), so it's Alex's income and not Sam's.
- T3: other income $5,000, all payable to a beneficiary (s. 104(6)(b)'s A). The trust's s. 104(4)(a) day is determined
  by the later death, Sam's, not yet occurred at the start of 2026, so B(i)(A) is what became payable to a beneficiary
  other than the individual whose death that is: Alex's $2,500. Sam's $2,500 became payable to Sam, that individual,
  whoever's income s. 74.3 then makes it, so it isn't in B. Deducted $2,500; taxable income $2,500 at the top rate:
  federal 33% $825.00, Ontario 20.53% $513.25 (Taxation Act, 2007 s. 7.1(1)); minimum tax 20.5% of $2,500, $512.50,
  under the regular federal tax: $1,338.25, paid on its balance-due day in 2027. Slips, both in Alex's name (T4013):
  Alex's own $2,500, not deducted (paid to the first to die), and Sam's $2,500 reported as the transferor's, deducted.
- Alex's T1 (the final return): other income (line 13000) $5,000; Sam's $2,500 comes into the household's cash. Sam's
  T1: nothing from the trust.

## 2027

- The trust pays 2026's $1,338.25 on its balance-due day, March 31, 2027, out of its investments; they earn 5% a year,
  reinvested (the amount the engine's growth convention gives, not worked here: under $5,000).
- December 31: Sam, the only income beneficiary alive, is paid all of it (EQUAL among those it may pay).
- s. 74.3(1)(a): Alex died at the end of 2026, so no period of 2027 is one in which Alex is resident in Canada and Sam
  Alex's spouse: nothing is attributed; the payout is Sam's (s. 104(13)), one slip, Sam's, its other income.
- The s. 104(4)(a) day is the end of December 31, 2027, Sam's death (the later of the two): the investments are deemed
  disposed of at their value, which is their cost (all their income reinvested at cost, every sale at cost): no gain.
  The payout to Sam, the individual whose death that is, is deducted (B(i)(A) takes only what's payable to others, none;
  (B) the deemed gain, nil). Tax nil.
- Sam's T1 (the final return): line 13000 the payout.

Alex's and Sam's tax is the personal tax calculator's, not worked here.

2026-11-15, a trust's payouts at the cent: the figures that moved, 2027's payout to the survivor $4,949.71 to $4,949.70,
the household's cash and estate a cent less and the trust's investments a cent more ($98,661.75 to $98,661.76), its net
income $0.01. The holdings' 2027 interest is $4,949.705363, paid out with every digit; it is now paid to the cent,
rounded down so no payout passes the income (s. 104(6)(b)): $4,949.70, the $0.005363 kept, the trust's income.
