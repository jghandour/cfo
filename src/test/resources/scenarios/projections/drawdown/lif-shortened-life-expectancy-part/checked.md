Checked by hand: Alex (born January 1, 1970, retired, alone, dying at the end of 2030) holds an Ontario LIRA of $40,000
and $10,000 in chequing; no returns, no inflation. A physician states in March 2027 that an illness is likely to shorten
Alex's life expectancy to less than two years (`shortenedLifeExpectancyFrom`, 2027-03-01), and Alex has the plan take
$15,000 a year (`shortenedLifeExpectancyWithdrawal`).

- Reg. 909 Schedule 3 s. 8(1): the owner may withdraw all or part of the money in the account on such a statement
  (`locked-in/on.json` `shortenedLifeExpectancyAllowsPart: true`).
- 2026: $0 comes out of the LIRA.
- 2027, January 1: $15,000 is withdrawn, taxable as an RRSP withdrawal (ITA s. 146(8)), withheld at 20% ($3,000
  withheld, $12,000 into chequing; Reg. 103(4)). The LIRA closes at $25,000; `unlocked` is $15,000.
- 2028, January 1: $15,000 out, $12,000 into chequing, LIRA closing at $10,000.
- 2029, January 1: lesser of $15,000 and the $10,000 left: $10,000 out, withheld 20% ($2,000), $8,000 into chequing;
  LIRA closes at nil, `unlocked` $10,000.
- 2030: nothing left ($0 withdrawn).
