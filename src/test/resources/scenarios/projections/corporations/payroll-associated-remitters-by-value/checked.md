# An associated group's average two years on, the association from the shares' values

Checked by hand when added (2026-11-12), worked from the law before the engine ran: ITA s. 256(1)(a), (1.2)(c) and s.
251(2), (6), s. 248(1) "common-law partner", and Income Tax Regulations s. 108(1), (1.1) and (1.2) (stored in
src/test/resources/law). It pins that a year's payroll can ask the association in the employer's taxation year ending in
the second calendar year after the year before (s. 108(1.2): next year's, which the plan hasn't run) where the shares'
values decide it: next year's group as known while the year is worked out (docs/model/association.md, Conventions),
never next year's own values.

Alex (72 in 2026, so no CPP; each salary EI-exempt) owns AlexCo outright. SamCo has 100 common shares, all Sam's, and
1,000 non-voting preferred shares, all Alex's, redeemable for $100,000 in all (no specified class terms, so not a
specified class, s. 256(1.1)). Alex and Sam lived common-law from 2010 until 2020: no longer common-law partners (s.
248(1)), not married or connected by blood or adoption, so not related (s. 251(2)(a), (6)). Each corporation opens with
$350,000 of cash at no return, has no income and pays Alex a single $100,000 salary on December 15 of 2026, 2027
and 2028. No inflation, no remittances given for the years before the plan (`remittedBefore`).

- Each pay withholds W = $21,309.86 of income tax (payroll-associated-remitters-third-year: the same pay, the same
  tables at no inflation), nothing else remitted: Alex's net pay $78,690.14. With no income, neither corporation has tax
  to pay; each year's salary is a loss, worth nothing in a wind-up.
- Association (s. 256(1)(a): both controlled by the same person). Sam controls SamCo by its votes; Alex is deemed to
  control it too where his shares are worth more than half of all its issued shares (s. 256(1.2)(c)). The values are the
  opening's in 2026 and the year before's end after (docs/model/association.md): the preferred at its $100,000, the rest
  to the common.
  - 2026: SamCo's opening $350,000, the preferred 28.6%: not associated.
  - 2027: SamCo's end of 2026, $350,000 less the year's $100,000 salary (paid or owed), $250,000, the preferred 40%: not
    associated.
  - 2028: its end of 2027, $150,000, the preferred 66.7%: Alex controls both, associated.
  - As known in 2027 (the year before's end, 2026's), 2028's group is 2027's: not associated. As known in 2028, 2029's
    is 2028's: associated.
- Remitter types (s. 108(1.1), (1.2): the average monthly withholding of the second calendar year before, with the
  corporations associated in the employer's taxation year ending in the second calendar year after it):
  - 2026: 2024 and 2025 have no amounts: no average, each remits under s. 108(1), by the 15th of the next month.
    December 15's W is due January 15, 2027: owed at 2026's end (`payrollRemittancesOwing` $21,309.86 each).
  - 2027: 2025 has no amounts: no average, each regular, December 15's W owed at the year end. Its year before (2026) is
    given with the other's amounts and the association in 2028 as known in 2027 (not associated); with neither s.
    108(1.11)'s election nor (1.12)'s opt-in, it decides nothing here. The run reaches it without asking 2028's values
    (before this check it stopped: "2027 isn't filed yet").
  - 2028 reads 2026, the group as associated in 2028 (associated): 2 × W = $42,619.72 over the one month with something
    to remit, from $25,000 and under $100,000, so each remits as threshold 1 (s. 108(1.1)(a)): December 15's by December
    25, Christmas Day, so Tuesday December 26 (Interpretation Act ss. 26, 35(1)), nothing owed at 2028's end. Each one's
    own W alone would have made it a regular remitter, owing W into 2029.
- Cash: each corporation $350,000 − 3 × $100,000 = $50,000 at 2028's end, nothing owed.
