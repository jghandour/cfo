# Alex's interest-free loan, then Alex's gift between two dividends: all of Sam's income from the trust is the loan's (s. 56(4.1))

Worked from the law before the engine ran (2026-11-14, an independent review's finding). As
family-trust-reversionary-gift-beside-loan-to-split (Alex and Sam marry on January 1, 2027, so in 2026 Sam is no
designated person in respect of Alex, s. 74.5(5), and s. 74.3 doesn't reach Sam; Alex a capital beneficiary only, the
trust paying Sam all its income, SHARES, Sam 1; both born 1970, retired, no other income; Ontario), but Alex's $50,000
loan at 0% (`mainReasons` left true) buys OpCo's common shares on January 1, 2026 and Alex's $50,000 gift as many again
on July 1; OpCo pays non-eligible dividends of $10,000 on June 30 and $10,000 on December 31.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 75(2): the gift's shares, substituted for Alex's $50,000 (s. 248(5)) and held on condition that they may revert to
  Alex ((a)(i)): "any income ... from the property" is Alex's. June's dividend is none of it (the gift's shares didn't
  exist); December's half, $5,000.00, is.
- s. 104(13): Sam includes the trust's income paid Sam. After s. 75(2) the trust's income for the year is the loan's
  shares' alone: June's $10,000.00 and December's other half, $5,000.00, $15,000.00, all paid Sam.
- s. 56(4.1)(a)(i), (b)(ii), (c)(i): a loan from Alex, not at arm's length with Sam, one of its main reasons to have the
  income of the property it enabled the trust to acquire taxed in Sam's hands; "any income of the particular individual
  for a taxation year from the property" is deemed Alex's. Sam's income for 2026 from the trust is $15,000.00, the
  trust's income for the year all from the loan's shares, so all of it is from the property: $15,000.00 Alex's. Neither
  exception: s. 74.1 neither applies nor would but for s. 74.5(3) (Sam no spouse in 2026); s. 75(2) doesn't apply to
  that income (it reaches the gift's shares' alone).
- The year's measure, not each dividend's: (c) speaks of the individual's income "for a taxation year from the
  property", and the trust's income from OpCo is one pool: the loan's shares' share of what s. 75(2) leaves the
  beneficiaries in the year is $15,000.00 of $20,000.00 less s. 75(2)'s $5,000.00, all of it. Where a beneficiary's
  split income kept part of a gift's income in the trust (s. 74.5(13) leaving s. 75(2) off it), that part would be the
  trust's income too and in the whole, each beneficiary's income from the trust the same share of it.

## 2026

- June 30: $10,000.00 paid Sam, none of it s. 75(2)'s, all s. 56(4.1)'s: Alex's.
- December 31: $10,000.00 paid Sam: $5,000.00 the gift's, Alex's under s. 75(2); $5,000.00 the loan's, Alex's under s.
  56(4.1).
- T3: total income $20,000.00; the s. 75(2) $5,000.00 on a slip in Alex's name, s. 56(4.1)'s $15,000.00 on another ("as
  that of the transferor"); net and taxable income nil, tax nil. The trust's cash nil.
- T1s: Alex line 12010 $20,000.00 actual ($5,000 s. 75(2)'s, $15,000 s. 56(4.1)'s), $23,000.00 taxable. Sam: nothing.

Before this fix the engine scaled the year's share, $15,000.00 of $20,000.00 = 0.75, by each payout's own s. 75(2) part:
June 0.75 x $10,000.00 = $7,500.00; December 0.75 x $10,000.00 / $5,000.00 = 1.5, capped at 1, $5,000.00: $12,500.00
Alex's under s. 56(4.1), $2,500.00 left Sam's.

## 2027

No dividend and no interest: nothing on either T1 from the trust.

## After the engine ran (2026-11-14)

The engine agrees on every figure above: slips in Alex's name of $15,000.00 and $5,000.00 (s. 75(2)'s), Sam nothing, the
T3's allocations $20,000.00 (both slips), net income, tax and cash nil, Alex's $20,000.00 of income. The figures before
the fix are read from the code, not run.
