# A family trust's investments, their income kept

Worked from the law before the engine ran (2026-11-11). Alex's family trust (an inter vivos trust, created January 1,
2026, Alex its only beneficiary, KEEP) holds $100,000 of investments (`holdings`, a summary at cost, 5% a year, of which
3% interest and 2% eligible dividends, reinvested) and nothing else. The plan runs 2026 and 2027. Ontario.

## 2026

- The holdings earn 5% of $100,000 over the year (a full year's yield base is the value at the start): interest $3,000
  (s. 12(1)(c), (3)) and eligible dividends $2,000 (s. 12(1)(j), s. 82(1)), reinvested: the cost base rises with them to
  $105,000, the value 105,000. Nothing realized.
- T3: interest (line 5, other investment income) $3,000, actual dividends $2,000, gross-up (s. 82(1)(b)(ii), 38%) $760;
  total income $5,000, net and taxable income $5,760.
- Federal: 33% (s. 122(1)(a), s. 117(2)(e)) x $5,760 = $1,900.80; dividend tax credit (s. 121(b), 6/11 of the gross-up)
  $414.5455, $414.55; federal tax $1,486.25. Minimum tax: adjusted taxable income (s. 127.52(1)(f), no gross-up) $5,000,
  no exemption for this trust, 20.5% = $1,025.00, under the regular tax: none.
- Ontario: 20.53% (Taxation Act, 2007 s. 7.1(1)(a)) x $5,760 = $1,182.528, $1,182.53; dividend tax credit (s. 19.1(b),
  36.3158% of the gross-up) $276.00; no surtax (s. 16(5)); Ontario tax $906.53.
- Total tax (line 50) $2,392.78, its balance-due day March 31, 2027 (90 days after the year end, s. 248(1) "balance-due
  day" (a)(ii)). Investments at the year end $105,000.00; cash nil.

## 2027

- The holdings grow from January 1 to March 31 (89 days of 365) at 5%: $105,000 x 1.05^(89/365) = $106,256.6219; the
  growth all distributed (3/5 interest, 2/5 eligible dividends) and reinvested, so the cost base equals the value.
  2026's tax, $2,392.78, is sold out of them on March 31: no gain (cost base = value).
- March 31 to January 1, 2028 (276 days): ($106,256.6219 - $2,392.78) x 1.05^(276/365) = $107,767.2936.
- The year's distributions: the growth, $1,256.6219 + $1,510.6717 = $5,160.0736: interest $3,096.0442, eligible
  dividends $2,064.0294 (the T3's $3,096.04 and $2,064.03), gross-up 38% $784.33; taxable income $5,944.40.
- Federal: 33% = $1,961.65; credit 6/11 of the gross-up $427.82; $1,533.84. Minimum amount 20.5% x $5,160.07 =
  $1,057.82, under it: none. Ontario: 20.53% = $1,220.39, credit $284.84, $935.55. Total $2,469.39, due March 30, 2028.
- Investments at the year end $107,767.29; cash nil; tax paid in the year $2,392.78.

## Elsewhere

- Nothing reaches the household: the trust pays nothing out.

The engine agreed with every figure above.

## 2026-11-11: the trust's cash and investments in the heirs' figures

At the end of the plan the heirs' figures count what the trust holds for the family, untaxed at the death as its shares
are: its cash $0.00 and investments $107,767.29 at the last year's end, less the T3 tax it still owes, $2,469.39
(docs/model/trusts.md). familyShares $0.00 to $105,297.90, toHeirs $411.50 to $105,709.40 (real the same, the plan's
inflation nil). No other figure moved.
