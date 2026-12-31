Checked by hand when added (2026-10-30), before the engine ran, against ITA s. 40(3.3), (3.4), s. 88(1) and (1)(e.2)
(read at Justice Laws, 2026-10-30): a wholly owned subsidiary's suspended loss at a winding-up to which s. 88(1) applies
isn't realized by (3.4)(b)(v)(B) ("other than a winding-up to which subsection 88(1) applies"); the parent is the same
corporation as the subsidiary for s. 40(3.4) (88(1)(e.2) applies 87(2)(g) to (l), so (g.3)), so while a person
affiliated with it still holds the property ((i)) the loss is the parent's, realized as the parent's own winding-up
begins.

Alex (born 1976, life expectancy 50) holds HoldCo (no shares entered, the only shareholder), which holds all of SubCo.
No returns, no loss harvesting, no inflation; Alex dies in 2026, so the plan is 2026 alone.

- SubCo holds $10,000 of cash and XEQT worth $20,000 at a cost of $30,000. March 1 it sells it all: a $10,000 loss.
  March 10 HoldCo, affiliated with it (it controls it), buys $20,000 of XEQT and holds it to the end: the loss is deemed
  nil and suspended (s. 40(3.3), (3.4)(a)), all of it ($20,000 bought against $20,000 sold), and still suspended at the
  year end (HoldCo holds the XEQT). SubCo ends 2026 with $30,000 of cash and nothing else: no income, no tax, CDA nil.
- HoldCo ends 2026 with no cash, VFV worth $50,000 at a cost of $10,000 and XEQT worth $20,000 at its $20,000 cost: no
  income, no tax.

The shares are valued by the wind-up the day after the year end (2027-01-01; 2026's tables), SubCo's into HoldCo first:
- SubCo's winding-up is s. 88(1)'s (HoldCo holds every share), and HoldCo, affiliated with it, still holds XEQT it
  bought within 30 days of the sale (the substituted property) as SubCo winds up, so (i) hasn't been met: the $10,000
  goes to HoldCo. SubCo pays out its $30,000: no paid-up capital, CDA nil, no GRIP, all a non-eligible dividend, no
  RDTOH so no refund and no Part IV for HoldCo (connected, its share of a nil refund); HoldCo deducts the dividend (s.
  112). (Before: SubCo realized the loss itself, a $5,000 net capital loss with no gain in its three years before to
  carry back to, and it paid out the same $30,000.)
- HoldCo is held by Alex (s. 88(1) doesn't apply): its winding-up realizes the $10,000 ((v)(B)). Its sales: VFV a
  $40,000 gain, XEQT none; with the loss, $30,000 of net gains, $15,000 taxable, all aggregate investment income.
  Federal 38% less the 10% abatement, $4,200, plus the 10⅔% refundable tax, $1,600; Ontario 11.5%, $1,725: $7,525
  (tax/corporate/2026/federal.json, on.json). Non-eligible RDTOH 30⅔% × $15,000 = $4,600, all refunded (38⅓% of what it
  pays is more); CDA the gains' non-taxable half, $15,000.
- HoldCo pays out $30,000 + $70,000 − $7,525 + $4,600 = $97,075: a $15,000 capital dividend and $82,075 non-eligible.
  (Before: $40,000 of gains, $20,000 taxable: tax $10,033.33, refund $6,133.33, $96,100 paid out.)

Alex's shares are worth $97,075, all gain (no cost base): $48,537.50 taxable, his only income.
- Federal: 14% × ($48,537.50 − $16,452) = $4,491.97 (tax/personal/2026/federal.json).
- Ontario: 5.05% × ($48,537.50 − $12,989) = $1,795.20, no surtax or reduction; the health premium $450 + 25% ×
  ($48,537.50 − $48,000) = $584.38 (tax/personal/2026/on.json).
- `sharesFinalReturnTax` $6,871.55: the pipeline (the estate's tax on $82,075 of non-eligible dividends, with no
  personal amount, is more).
- The pipeline forgoes HoldCo's $4,600 dividend refund (s. 129(1)), left as RDTOH: the estate's `shares` and
  `secondaryWill` $97,075 − $4,600 = $92,475; `afterTaxEstate` and `toHeirs` $92,475 − $6,871.55 = $85,603.45 (no
  probate: nothing under the primary will).

Run with the wind-up as it was (the loss realized in SubCo), the engine gave the figures marked "Before": HoldCo's
$96,100, the estate's shares $89,966.67 ($6,133.33 forgone) and the final return's $6,656.81 on a $96,100 gain. Both
corporations are in one associated group, so no warning.
