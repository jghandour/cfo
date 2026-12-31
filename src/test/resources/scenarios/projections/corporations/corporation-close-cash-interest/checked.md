Checked by hand (2026-11-20), before the engine ran, from the projection's rule (docs/model/projection.md: a corporation
closing sells what it holds at the end of its closing day, "the last of the corporation", and nothing of it grows after
that day; a cash account's interest is its balance grown at (1 + r)^(days / days in the year) over each period between
flow dates, at the cent, half up). OpCo, held by HoldCo, has $10,000 in a savings account at 3% and nothing else; it
closes on June 30, 2026, with no flow before.

- Its growth runs from January 1 to the end of June 30: 181 days (31 + 28 + 31 + 30 + 31 + 30), and no more. $10,000 ×
  (1.03^(181/365) − 1) = $147.6588..., so $147.66 of interest, its 2026 row's `cashInterest` and the interest on its T2.
  Before the fix (the review's S3 and S4) it grew June 30 twice and on to December 31: about $300.
- Its T2 for 2026 takes the $147.66 as aggregate investment income: 38⅔% federal (38% less the 10% abatement, plus 10⅔%,
  ITA ss. 123, 124, 123.3) and 11.5% Ontario, with 30⅔% of it to its non-eligible RDTOH (s. 129(4)), about $45.28.
- Nothing of OpCo grows after June 30: its savings stand at $10,147.66 from then until its tax is settled and its cash
  paid up on December 31.

Then checked against the response, by hand: the T2's lines in dollars, $148 of aggregate investment income, federal tax
$57 ($56 basic less $15 abatement plus $16 refundable), Ontario $17, $74 in all, and $45 to the RDTOH, refunded on the
dividends paying up its cash ($45, s. 129(1)). So HoldCo takes $10,147.66 − $74 + $45 = $10,118.66 on December 31, and
pays $45 of Part IV tax on it (s. 186(1)(b): its share of the payer's refund), leaving $10,073.66 in 2027. The rest of
the response (Alex's years) is recorded, not worked here.
