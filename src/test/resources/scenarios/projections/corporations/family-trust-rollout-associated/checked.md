# A rollout of OpCo's shares to a minor, OpCo still associated with Alex's HoldCo

Worked from the law before the engine ran (2026-11-11); what's checked is the association by period and the business
limit. family-trust-associated's plan (the family trust, Alex and Sam its discretionary beneficiaries, holds all of
OpCo's shares; Alex holds all of HoldCo's), with a rollout: on June 30, 2026 the trust distributes all its OpCo shares
to Sam (16, Alex's child, a dependant), in satisfaction of Sam's capital interest (s. 107(2): at cost, no gain).

- January 1 to June 29, 2026: as there, s. 256(1.2)(f)(ii) deems Alex, a discretionary beneficiary, to own every share
  the trust owns: Alex controls both, associated (s. 256(1)(b)).
- From June 30: Sam owns OpCo's shares directly. s. 256(1.3): shares owned by a child under 18 are deemed owned by each
  parent, so Alex still owns them for association: associated through 2027 (Sam is 17 throughout it).
- Association is for corporations associated "at any time in the year" (s. 256(1)): 2026 and 2027 both, one $500,000
  business limit (s. 125(2), (3)) shared as there: OpCo's $500,000, HoldCo's nil.
- Sam's shares count in the heirs' figures as a dependant's, as the trust's did.

The engine agreed with the association and the business limits (every corporation's figure as
family-trust-associated's).

## The dividend, worked after the engine ran

The base plan's $50,000 non-eligible dividend on OpCo's common shares on December 31, 2026, which the trust paid Alex
there, missed in the check above: the shares are Sam's from June 30, so it's Sam's (a dependant, taxed outside the
plan): it leaves the plan, warned (DEPENDANT_DIVIDENDS, $50,000). The trust receives nothing (its T3 nil), Alex has no
income and no tax ($600 there), and the child benefits and sales tax credits on Alex's nil net income rise (their
calculators', checked by their own scenarios): $4,321.50 and $940.00 over the plan. Alex's chequing at the end
$5,261.50; toHeirs $5,261.50 + Sam's shares $10,000.00 (a dependant's, OpCo's wound-up cash) = $15,261.50.

Updated for 2027 reference data (2026-12-21): `years[year=2027].nominal.childBenefits` 4321.5 -> 4429.5;
`summary.totals.nominal.childBenefits` 4321.5 -> 4429.5.
