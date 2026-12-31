Checked by hand when added (2026-12-05).

`gifts-carried-back-last-death` with HoldCo, Alex's alone ($60,000 of cash, a $40,000 capital dividend account, no cost
base), taxed at Alex's death, the plan's last (s. 70(5)). What this scenario pins is the re-review's S-2
(docs/model/personal-tax.md, In the projection, Gifts carried back at a death decided after the run): the final return
as filed with the shares' gain still leaves gifts, so they go back after the run, the shares at death are worked again
on the returns as then filed, and the gain they deem is the one the decision read. Each year's tax before gifts is the
tables' and the personal tax model's, read from the response.

- The shares at death (`sharesWay` LOSS_CARRY_BACK): $10,000 of the $60,000 gain stays on the final return (the capital
  dividend's stop-loss, s. 112(3.2), the estate a trust), the same on both workings: taxable income $98,873 + $5,000 =
  $103,873.
- 2027, the final return: federal tax before the gifts $14,238.41 (`federalDonationCredit`). The least claim whose
  credit takes it: $200 + ($14,238.41 − $28) / 29% = $49,201.40 (29% × $49,001.40 = $14,210.41 at the cent). It leaves
  $90,000 − $49,201.40 = $40,798.60.
- 2026, the year before (federal $13,113.74, Ontario $6,722.75 with its $25.79 surtax and the $750 premium): it claims
  all $40,798.60, $28 + 29% × $40,598.60 = $11,801.59 of federal credit; Ontario's $10.10 + 11.16% × $40,598.60 =
  $4,540.90, which takes the surtax away too. The refund: $11,801.59 + $4,540.90 + $25.79 = $16,368.28
  (`giftCarryBacks.p1`: gifts $40,798.60, refund $16,368.28).
- What it changes of the tax the run filed (without the gain): 2026's $16,368.28, and 2027's: its return without the
  gain, its claim held at $49,201.40 where the run's chose $45,304.85, has $3,896.55 more of Ontario credit at 11.16%,
  $434.86, its basic Ontario tax $901.24 to $466.38, which Ontario's tax reduction then takes by 2 × $300 − $466.38 =
  $133.62: $568.48 less. The estate's after the plan: `reassessedTax` -$16,936.76; `taxOwing` -$16,345.64 with the
  shares' $591.12 (`sharesFinalReturnTax`: the return's $1,673.88 less its $1,082.76 without the gain).

Worked again (2026-12-06) for the gifts of a death decided after the run going back to the year before before the shares
at death are worked, on the final return with every gain but the shares' (docs/model/estates.md, Conventions), each way
of the shares then claiming its own of what's left, the claim no longer held. The carry-back is now
`gifts-carried-back-last-death`'s: the final return without the shares claims $45,304.85 and leaves $44,695.15, all of
which 2026 claims (`giftCarryBacks.p1`: gifts $44,695.15, refund $17,933.14), the final return filed again as filed
($1,651.24), so `reassessedTax` is the refund alone, -$17,933.14. The final return keeps $45,304.85, all its federal tax
without the shares can use, so each way's gain is taxed with no gift left to claim against it:

- Loss carry-back: $10,000 of the gain stays, $5,000 taxable: federal 20.5% × $5,000 + 14% × 15% × $5,000 of age amount
  lost = $1,130.00, Ontario 9.15% × $5,000 = $457.50 (no surtax, no reduction past $901.24 of basic tax); the T3 on the
  $20,000 non-eligible dividend, no gifts (the $90,000 were Alex's in life, none the estate's): federal $3,220.00 −
  $2,076.92 = $1,143.08, Ontario $1,161.50 − $456.85 = $704.65. `taxOnShares` $3,435.23.
- 50% solution: line 100 $30,000 carries the whole $60,000 loss back, no gain stays; the T3 on $30,000, $34,500 grossed
  up: federal $4,830.00 − $3,115.38 = $1,714.62, Ontario $1,742.25 − $685.27 = $1,056.98: $2,771.60. At line 100
  $30,000.10 (the engine's), $0.10 of gain stays ($0.05 taxable: $0.01 federal, $0.01 Ontario) and the T3's dividend is
  $29,999.90, $34,499.89 grossed up: federal $4,829.98 − $3,115.38 = $1,714.60, Ontario $1,742.24 − $685.27 = $1,056.97:
  $2,771.57, `taxOnShares` $2,771.59, a cent less. The double tax's whole $30,000 more of taxable gain costs more than
  either.
- So the way is FIFTY_PERCENT_SOLUTION (`sharesEstateTax` $2,771.57, `sharesFinalReturnTax` $0.02, `taxOnShares`
  $2,771.59), where the held claim had left the loss carry-back's gain room to claim $3,896.55 more of the gifts the
  year before now has. The estate's `refund` is `gifts-carried-back-last-death`'s $36,298.05 less the shares' $0.02,
  $36,298.03; with the shares' T3 $923.84 more and the probate $15 more (a $1,000 step more of the estate's value),
  `afterTaxEstate` and `toHeirs` are $648.64 more, $348,421.73 ($1,587.48 − $923.84 − $15).
