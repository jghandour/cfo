Checked by hand (2026-11-15), worked from the law before the engine ran: a chain of subsidiaries wound up in one year
passes the deepest one's losses all the way to the top (s. 88(1.2), s. 111(1)(b), read in src/test/resources/law/).

Alex holds all of HoldCo; HoldCo all of MidCo; MidCo all of SubCo. SubCo has $20,000 of net capital losses carried
forward from before the plan (`opening.netCapitalLosses`) and $10,000 of cash; MidCo $10,000 of cash, HoldCo $100,000.
SubCo winds up into MidCo and MidCo into HoldCo on December 31, 2026, each under s. 88(1). Nothing earns, no inflation.
The plan lists MidCo before SubCo, so the projection meets the parent first.

- SubCo's loss, not deducted by it (s. 88(1.2)(a)) and deductible by it in a year after its winding-up began on the
  assumption it had one ((b)), is deemed MidCo's "for the purposes of this subsection", s. 111(1)(b) and s. 111(3).
  Being MidCo's for (1.2) itself, it passes on MidCo's own winding-up into HoldCo, deductible by MidCo in a year after
  that winding-up began: HoldCo's for its taxation years commencing after MidCo's winding-up began, from 2027. No
  control is acquired ((c)).
- HoldCo's 2027 and 2028: no gains to use it on, so it carries $20,000 of net capital losses (`netCapitalLosses`, its
  return's Schedule 4 `tax.netCapitalLosses` the same); SubCo and MidCo, closed, carry none from 2027.
- Before this change the projection passed MidCo's losses (none of its own) to HoldCo first and SubCo's to MidCo after,
  MidCo already closed: HoldCo's 2027 and 2028 showed nil, the $20,000 left on a closed MidCo (confirmed by running the
  scenario with the change taken out).

Not checked by hand: HoldCo's other figures, Alex's, and the shares at Alex's death in 2028 (the $20,000 used on
HoldCo's wind-up).
