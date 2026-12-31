# A dividend before a family trust's rollout and one after it

Worked from the law before the engine ran (2026-11-11). The plan of family-trust-dividends-kept (Alex's family trust, an
inter vivos trust created January 1, 2026, Alex and Sam its beneficiaries, keeping all it receives, holds all 100 of
OpCo's common shares; OpCo holds $60,000 of cash earning nothing; the plan runs 2026 and 2027, Alex alive through 2027;
Ontario), with OpCo's dividend on its common shares now $25,000 non-eligible on June 30 and December 31, 2026, and a
rollout: on September 30, 2026 the trust distributes all its OpCo shares to Sam (16, a dependant), a beneficiary with a
capital interest, in satisfaction of it (s. 107(2): at their cost amount, no gain; s. 107(4.1) doesn't apply, nothing
contributed on s. 75(2)'s conditions).

## Who receives each dividend

- June 30: the trust holds the shares; the $25,000 is its taxable dividend (s. 82(1)(a)(i)).
- December 31: Sam holds them (from September 30); the $25,000 is Sam's. Sam is a dependant, not taxed in the plan: it
  leaves the plan, warned (DEPENDANT_DIVIDENDS, 2026, $25,000).
- OpCo's cash: $60,000 - $50,000 = $10,000; no dividend refund (no RDTOH).

## 2026 T3 (as family-trust-dividends-kept's, on $25,000)

- Actual dividends (line 3) $25,000; gross-up (15%) $3,750; net and taxable income $28,750.00.
- Federal: 33% x $28,750 = $9,487.50; dividend tax credit $3,750 x 9/13 = $2,596.1538; federal tax $6,891.3462. Minimum
  amount 20.5% x $25,000 = $5,125, under the regular tax: none.
- Ontario: 20.53% x $28,750 = $5,902.375; dividend tax credit 22.895% x $3,750 = $858.5625; Ontario tax $5,043.8125.
- Total tax payable (line 50) $11,935.1587, $11,935.16; paid on March 31, 2027 (the balance-due day).
- Cash at the end of 2026 $25,000.00; at the end of 2027 $25,000 - $11,935.1587 = $13,064.8413, $13,064.84.

## 2027 T3

- No income: nil.

## At Alex's death (December 31, 2027)

- Sam's shares count in the heirs' figures as a dependant's (`familyShares`: OpCo's wind-up, $10,000.00), as the trust's
  did in family-trust-dividends-kept; Alex's own estate is unchanged, so `toHeirs` is that scenario's $15,261.50.

The engine agreed with every figure above.

## 2026-11-11: the trust's cash in the heirs' figures (slice 10c)

At the last death the heirs' figures also count what the trust holds besides shares, its cash and investments at the
last year's end less the T3 tax it still owes, held for its beneficiaries and untaxed at the death as its shares are
(docs/model/trusts.md). The rollout took its shares, not its cash: $13,064.84 at the end of 2027 (above), no
investments, and nothing owed (2027's T3 nil). familyShares $10,000.00 + $13,064.84 = $23,064.84; toHeirs $15,261.50 +
$13,064.84 = $28,326.34. That is the only change: slice 10c landed beside the rollout's scenario, and every other figure
is as before. The engine agreed.
