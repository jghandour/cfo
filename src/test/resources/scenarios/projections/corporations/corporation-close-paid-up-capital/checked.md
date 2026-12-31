Checked by hand (2026-11-07), worked from the law before the engine ran: a closing corporation's pay-up returns its
shares' paid-up capital first (ITA s. 84(2): the dividend deemed is what's distributed less the reduction of the paid-up
capital), the rest a non-eligible dividend refunding its RDTOH (s. 129(1)(a)(ii)), its holder's Part IV its share of
that refund (s. 186(1)(b)); read in src/test/resources/law/.

OpCo, in the family group, holds $100,000 of cash (no income, no returns) and opens with $20,000 of non-eligible RDTOH,
no CDA, GRIP or eligible RDTOH; its 100 common shares have $90,000 of paid-up capital, all held by HoldCo (their cost to
it $90,000). It closes on June 30, 2026; Alex holds HoldCo.

- OpCo pays up its cash and the dividend refund the pay-up brings, R. Of that, $90,000 reduces the paid-up capital (s.
  84(2)(b)), so the dividend deemed is $10,000 + R, non-eligible (no CDA or GRIP), and R = min(38⅓% × ($10,000 + R),
  $20,000) (s. 129(1)(a)(ii)(A); no eligible RDTOH for (B)). Solved: R = $10,000 × 23/37 = $6,216.216…, so $6,216.22 by
  hand, the dividend $16,216.22 (38⅓% of it $6,216.2177).
- OpCo's 2026 net tax is the refund, −$6,216.22, settled at its close; it pays HoldCo $106,216.22: $90,000 of capital
  returned and a $16,216.22 non-eligible dividend. Its RDTOH closes at $13,783.78, never refunded.
- HoldCo: the dividend is deducted (s. 112(1)); its Part IV is its share of OpCo's refund, all of it, $6,216.22 (s.
  186(1)(b), connected), added to its non-eligible RDTOH. The capital returned isn't income: it's the proceeds of the
  shares it gives up (s. 54 "proceeds of disposition" (j) leaves the deemed dividend out), equal to their $90,000 cost,
  so no gain (the case enters that cost, as the engine doesn't work out a holder's gain on them: docs/roadmap.md).
- Paying the paid-up capital out as dividends, as the projection did before, made the dividend $100,000 + R and refunded
  all $20,000 ($120,000 paid up).

Once the engine ran: it has the refund a cent less, $6,216.21, the dividend $16,216.21, 38⅓% of which is $6,216.2138,
$6,216.21 to the cent, so it too is a pay-up and a refund that agree (the rounds reach it from below); OpCo pays
$106,216.21, its RDTOH closes at $13,783.79, and HoldCo's Part IV and non-eligible RDTOH are $6,216.21.

Not checked by hand: 2027 (Alex's death and HoldCo's value at it).
