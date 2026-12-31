Worked after the engine ran (2026-11-30), from shares-at-death-subsidiary's hand check (s. 70(5)(a), 83(2), 88(1), read
in src/test/resources/law/): the same plan, but OpCo closes on Alex's death, December 31, 2026, wound up into HoldCo
under s. 88(1) that day.

- OpCo stands immediately before Alex's death (a closing on the day of a death, docs/model/shares-at-death.md,
  Conventions), so his HoldCo shares are worth what they are in shares-at-death-subsidiary: OpCo's $100,000 of cash and
  CDA, all of it HoldCo's on OpCo's winding-up (a capital dividend of $100,000 elected, s. 83(2)), then Alex's estate's
  on HoldCo's the day after. `shares`, `sharesWay` and `taxOnShares` match shares-at-death-subsidiary's.
- OpCo's year shows the closing: its $100,000 paid to HoldCo as a capital dividend payable December 31 and its CDA nil;
  HoldCo's the $100,000 received, its CDA $100,000. The estate's wind-up keeps OpCo among its corporations with nothing
  left in it, so its $100,000 is wound up once, in HoldCo's.
