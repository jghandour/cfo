Checked by hand when added (2026-11-09), worked from the Act before the engine ran: ITA s. 40(1)(a)(i) and (b)(i) (each
holder's gain or loss on what they dispose of), s. 74.2(1)(a), (b) (a spouse's taxable capital gains less allowable
capital losses from dispositions of property the other transferred, or property substituted for it, are the
transferor's; their excess of losses is the transferor's allowable capital loss), s. 38 (half taxable).

Alex and Sam hold a joint account half each: an equity fund worth $10,000 that cost $2,000, each half its owner's own,
losing 20% a year. On January 1 2026 Alex moves $10,000 into it from his savings. Every December 31 its gains are
realized in place (`realizeGains` UNREALIZED_GAINS). No other income; no inflation. Both die at the end of 2027.

- 2026, January 1: the fund is $20,000 at $12,000. Alex's half: $5,000 at $1,000 his own and $5,000 at $5,000 he funded.
  Sam's half: $5,000 at $1,000 Sam's own and $5,000 at $5,000 Alex funded.
- 2026, December 31: down 20%, $16,000 at $12,000. Realizing all of it sells every unit and buys it back at $16,000:
  each holder disposes of $8,000 at $6,000, a $2,000 gain each (line 13200 before attribution, the capital property
  calculator's). Alex's half is all his own: his $2,000. Sam's half is identical units, so by s. 47(1)(b) each has the
  same cost base, Sam's total over the units: the $4,000 of value Alex funded is half the units, at half the $6,000, and
  its gain is half of Sam's $2,000, $1,000, from property substituted for what Alex transferred: Alex's (s. 74.2(1)(a),
  $500 taxable); Sam keeps $1,000. Line 13200: Alex $2,000 + $1,000 = $3,000 ($1,500 taxable); Sam $1,000 ($500
  taxable). $4,000 in all. Both under the basic personal amount: no tax.
- 2027, January 1: the whole balance, $16,000 at $16,000, moves to Sam's chequing: no gain. Nothing is left in the
  account at their deaths. The chequing's $823 more is the sales tax credits paid on the 2026 returns (the calculator's,
  not what this case checks).

The case it pins: a gain realized in place is each joint owner's by their share, shared within it among that owner's
funders by their share of the units alone (`Funders.realized`), as s. 47(1) gives every unit an owner holds one cost
base. Before, it was shared among every owner's funders by unrealized amounts in the gain's direction alone: Alex's
booked line was $1,600 and Sam's $2,400 ($4,000 by 2:3), where the calculator gives each holder $2,000, and
HouseholdIncome.filed's assertion named it. A first fix gave each owner their share but left out a funder at a loss:
$2,000 each, Sam's all Sam's. A second shared it by each funder's own cost base within the owner's part: Alex $1,000,
Sam $3,000, a funder at a $1,000 loss on units at the owner's one cost base, which s. 47(1) can't give.

Re-checked by hand (2026-11-09), from s. 47(1)(b) and s. 74.2(1)(a) before the run: each funder's part of an owner's
gain is their share of the owner's units, so Alex $3,000 and Sam $1,000 (was Alex $1,000, Sam $3,000); nothing else
moves.
