# A top-up on a class Alex shares with Sam, who isn't free of TOSI: Sam's part split income, and off the deemed interest

Worked from the law before the engine ran with the fix (2026-11-29): ITA s. 74.4(2), s. 120.4(1), (2), (3), s.
118(4)(a.2), read in src/test/resources/law/. HoldCo carries on a business ($100,000 of business income; with $1,000,000
of cash, not a small business corporation, (c)), Alex active in it (`activeInBusiness`). Its 100 common shares: Alex 50,
Sam 50 (Sam, Alex's spouse, born 1976 as Alex is, not active). HoldCo owes Alex $500,000 on his shareholder loan account
all of 2026 (repaid in 2027), one of its main purposes taken to be to benefit Sam
(`mainPurposeToBenefitDesignatedPerson`). Alex's income target tops his 2026 taxable income up to $40,000 with
non-eligible dividends from HoldCo. Neither has other income. Both die in 2027; only 2026 is checked. Ontario.

## TOSI (s. 120.4(1))

- Alex: HoldCo's business is his excluded business ((e)(ii)): free, so the fill can top him up.
- Sam: HoldCo's business is a related business in respect of Sam (Alex, related, actively engaged in it, (a)(ii)). Not
  Sam's excluded business (not active); the spouse's exclusion ((1.1)(c)(i)) needs Alex 64 before 2026 (he is 50); the
  plan declares no excluded shares for Sam (no `tosiExcluded`, no `excludedSharesFacts`). A dividend on the common
  shares pays Sam his shares' part with Alex's (OBCA s. 22(6)): a taxable dividend Sam receives on a private
  corporation's shares, "split income" (a)(i), taxed at the top rate (s. 120.4(2)) and deducted in computing income (s.
  20(1)(ww)).

## The rule (s. 74.4(2))

Sam is a designated person (s. 74.5(5), the spouse) and a specified shareholder (50% of the class, (a)). (d): $500,000 x
3% = $15,000.00. (g): Sam is a specified individual, and his dividends on HoldCo's shares are in his split income, so
what's included in his income for them, grossed up 15%, comes off; a top-up paid him in the year as any dividend is.

## The top-up (December 31, 2026)

t to Alex is t to Sam. Alex's taxable income: 1.15 t + the deemed interest, $15,000 - 1.15 t, never below nil: $15,000
while 1.15 t is under $15,000, then 1.15 t. So 1.15 t = $40,000: t = $34,782.61 (to the cent, half up), $69,565.22
declared; deemed interest nil.

## Alex's 2026 T1

- Line 12010 $34,782.61, grossed up $5,217.39: taxable income $40,000.00 (no interest deemed, line 12100 nil).
- Federal: 14% x $40,000 = $5,600.00 less the basic personal amount ($2,303.28; no spouse amount: Sam's income read
  without the s. 20(1)(ww) deduction, s. 118(4)(a.2), is $40,000) and the dividend tax credit (9/13 x $5,217.39 =
  $3,612.04): nil.
- Ontario: 5.05% x $40,000 = $2,020.00 less $655.94 and the dividend tax credit (22.895% x $5,217.39 = $1,194.52):
  $169.54, which the tax reduction (twice $300 less it) takes to nil. Health premium $300 + 6% x $4,000, capped:
  $450.00.
- Total $450.00.

## Sam's 2026 T1

- Line 12010 $34,782.61, taxable $40,000.00, all split income (line 23200): net and taxable income nil.
- Federal: 33% x $40,000 = $13,200.00, less the dividend tax credit on it (s. 120.4(3)), $3,612.04: $9,587.96.
- Ontario: 20.53% x $40,000 = $8,212.00 (Taxation Act, 2007 s. 12.1(2)), less $1,194.52: $7,017.48, no surtax; health
  premium on combined income, $40,000 (s. 24(0.1)): $450.00. Ontario $7,467.48.
- Total $17,055.44.

## Before the fix

A class part paid to a taxpayer holder not free of TOSI was neither split income on their return nor (g)'s: Sam's
$21,739.13 was taxed as ordinary dividends, the deemed interest stayed $15,000.00, and the top-up was t = $21,739.13.
