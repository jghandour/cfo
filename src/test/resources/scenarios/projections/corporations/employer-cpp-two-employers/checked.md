Checked by hand when added (2026-10-25), the employers' contributions.

OpCo and ServiceCo each pay Alex a $74,600 salary in 2026 (each $200,000 of business income); Alex dies at the year's
end (the rest of the estate isn't the point here).

- Each employer pays its share up to the year's maximums on its own pay (CPP Act s. 9; EI Act s. 68, 1.4 times the
  premiums it deducts, none past the maximum insurable earnings it has paid, s. 82(2)); nothing gives an employer back
  what two together pay past them. Each: CPP 5.95% × ($74,600 − $3,500) = $4,230.45 (none above the YMPE;
  `cpp/2026.json`), EI 1.4 × 1.63% × $68,900 (EI Act s. 68; `ei/2026.json`) = $1,572.30: payroll $80,402.75, and its
  business income after it $200,000 − $80,402.75 = $119,597.25 (before, the two shared one maximum: $2,323.23 + $786.15
  each, $122,290.62).
- Alex's own contributions are on all $149,200, as the return settles them (the excess two employers deduct comes back,
  s. 38): the enhanced CPP deduction 1% × $71,100 + 4% × $10,400 (to the YAMPE, `cpp/2026.json`) = $1,127.

Association (2026-11-07): p1 holds all of OpCo and ServiceCo, so the two are associated (ITA s. 256(1)(b)), derived from
the holdings since 2026-11-07: they share one business limit, to the larger business income first (Schedule 23, the
agreement the engine files), OpCo's 119,597.25 its business income. No tax moves (each one's income is within its
share). Ontario's business limit (Schedule 500, `businessLimitSubtotal`) is shared the same way.
