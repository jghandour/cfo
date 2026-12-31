Checked by hand when added (2026-11-20), before the engine ran, against ITA s. 40(3.3), (3.4), (3.5)(c), s. 88(1)(e.2)
and s. 87(2)(g.3) (src/test/resources/law/ita-2026-11-29.txt): a subsidiary's loss suspended in one year and still
suspended when it winds up into its parent under s. 88(1) in the next.

- The winding-up realizes nothing: s. 40(3.4)(b)(v)(B) names the time "at which the winding-up (other than a winding-up
  to which subsection 88(1) applies) of the transferor begins".
- The parent continues the subsidiary for s. 40(3.4): s. 88(1)(e.2) applies "paragraphs 87(2)(c), ... (g) to (l)" to the
  winding-up, reading "predecessor corporation" as "subsidiary" and "new corporation" as "parent", and s. 87(2)(g.3)
  reads "for the purposes of applying subsections 13(21.2), 18(15) and 40(3.4) to any property that was disposed of by a
  predecessor corporation before the amalgamation, the new corporation is deemed to be the same corporation as, and a
  continuation of, each predecessor corporation".
- So the loss is the parent's "immediately before the first time, after the disposition, (i) at which a 30-day period
  begins throughout which neither the transferor nor a person affiliated with the transferor owns" the substituted
  property or identical property acquired after the day 31 days before the period begins (s. 40(3.4)(b)(i)): in the
  parent's year that holds that day, on its Schedule 6, whatever year the loss was suspended in.

corporate-suspended-loss-subsidiary-closes-mid-year with SubCo closing on June 30, 2027 (into HoldCo, its only
shareholder), HoldCo selling its XEQT on September 1, 2027 and its VFV on October 1, 2027, and Alex dying at the end of
2027, so the plan is 2026 and 2027. No returns, no loss harvesting, no inflation.

- 2026, SubCo: March 1 sells its XEQT, $20,000 at a cost of $30,000: a $10,000 loss, deemed nil and suspended (s.
  40(3.3), (3.4)(a)): HoldCo, affiliated (it controls SubCo), buys $20,000 of XEQT on March 10 and holds it past the
  period's end. HoldCo holds it all year, so no 30-day period begins in which no one affiliated owns it: still suspended
  at the year end. SubCo has $30,000 of cash, no income, no tax, no net capital loss.
- 2026, HoldCo: $20,000 − $20,000 = no cash, VFV worth $50,000 (cost $10,000) and XEQT $20,000 (cost $20,000): net
  assets $70,000, no income, no tax.
- 2027, SubCo: no period begins before June 30 (HoldCo holds the XEQT), and its winding-up, s. 88(1)'s, realizes nothing
  ((v)(B)): the $10,000 passes to HoldCo then. SubCo has no gain or loss, no tax, no net capital loss; its $30,000 goes
  up to HoldCo, a non-eligible dividend (no CDA, GRIP or RDTOH; no Part IV), deducted by HoldCo (s. 112).
- 2027, HoldCo: September 1 sells the XEQT at its $20,000 cost, no gain; from then neither it nor anyone affiliated
  holds XEQT, so the $10,000 is its capital loss on September 1, 2027. October 1 sells the VFV, $50,000 at $10,000: a
  $40,000 gain.

| HoldCo, 2027                                   | From the law                                                 |
|------------------------------------------------|--------------------------------------------------------------|
| Capital gains or losses (Schedule 6)           | $40,000 − $10,000 = $30,000                                  |
| Taxable capital gains, all aggregate inv. inc. | $15,000                                                      |
| Total tax                                      | 28% × $15,000 = $4,200 + 10⅔% $1,600 + 11.5% $1,725 = $7,525 |
| Non-eligible RDTOH                             | 30⅔% × $15,000 = $4,600                                      |
| CDA                                            | $15,000 (−$5,000 September 1, +$20,000 October 1)            |
| Net assets                                     | $30,000 + $20,000 + $50,000 − $7,525 = $92,475               |

Rates: tax/corporate/2026/federal.json and on.json (2027 uses 2026's). SubCo's net capital losses nil in both years. The
engine as it was gave every figure above (run 2026-11-20): nothing moved. Alex's estate isn't worked here.
