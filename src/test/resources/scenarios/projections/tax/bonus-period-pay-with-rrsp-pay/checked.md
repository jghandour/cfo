Checked by hand when added (2026-11-21), from Income Tax Regulations ss. 100(3), 103(1), (2), the CPP Regulations s. 5
and T4127 (January 2026), before the engine ran, not from its output: February 27's pay's figures the bonus takes and
the bonus's deductions and withholding, which is what the scenario is for; the rest is regression. Before, the
projection sent the bonus a payPeriodRegularRemuneration the payroll calculator refuses (F + F5A above I).

Sam is paid $10 bi-weekly from Friday, January 2, 2026 by an employer outside the plan, $5,000 of that employer's pay
into the RRSP on February 26 (deducted with February 27's pay), and a $2,600 bonus to the salary on Friday, March 6, in
the period of February 27's pay (to March 12).

- February 27's pay: I = $10 + $5,000 = $5,010, F the RRSP pay's $5,000. CPP 5.95% × ($5,010 − $134.61) = $290.09 (the
  year's earlier $10 pays under their share of the exemption deduct none), its enhanced part (F5A) $290.09 × 1/5.95 =
  $48.75; EI 1.63% × $5,010 = $81.66. F + F5A = $5,048.75, past I: s. 100(3) deems the payment "the balance remaining
  after the deducting", nil at least, so it took $5,010 at most, and the bonus's period pay is I $5,010, F $5,010 −
  $48.75 = $4,961.25, F5A $48.75: its regular remuneration as s. 100(3) deems it, nil.
- The bonus's CPP 5.95% × $2,600 = $154.70 (s. 5(3)), its enhanced part $26.00 (F5B); EI 1.63% × $2,600 = $42.38.
- s. 103(1): the year's pays before it are already $5,050, so s. 103(2). Federal: s. 102 on the period's nil plus
  ($2,600 − $26.00) ÷ 26 = $99.00 a period, $2,574 a year, under the personal credits, less s. 102 on nil: nil.
- Ontario (T4127): A with the bonus 26 × $0 + $2,574 = $2,574, $5,000 or less, so T4127's 15% on a non-periodic payment,
  Ontario's 5% of it (reference/payroll/non-periodic/on.json): 5% × $2,600 = $130.00.
- So $130.00 is withheld from the bonus; it deposits $2,600 − $154.70 − $42.38 − $130.00 = $2,272.92. The year's other
  pays withhold nothing ($10 a period; February 27's I less its F and F5A is below nil). The year withholds $130.00.

The check first had Ontario's part nil, from the bracket and K1P, leaving out T4127's rule for an A of $5,000 or less;
the engine's $130 showed it, and the rule (as bonus-in-last-years-period's paid-alone figure has it) corrected the check
(2026-11-21).

2026-11-21, February 27's pay sending the RRSP what it leaves (CPP Act s. 21(1), EI Act s. 82(1), ITA s. 153(1): the
contributions, premiums and tax deducted from the remuneration paid; Income Tax Regulations s. 100(3)(c): the premium
the employer deducts and sends), worked again before the engine ran. Before, the RRSP took the whole $5,000 and the
pay's $10 deposited $10 − $290.09 − $81.66 = −$361.75.

- February 27's pay: I $5,010, its CPP $290.09 and EI $81.66 as above (neither reads F). The premium sent P is the most
  with P + $290.09 + $81.66 + the pay's tax ≤ $5,010. At P = $5,010 − $371.75 = $4,638.25 the tax: A = 26 × ($5,010 −
  $4,638.25 − $48.75) = 26 × $323.00 = $8,398, under the federal basic personal amount ($16,452) and Ontario's
  ($12,989): nil. So $4,638.25 goes into the RRSP (its deposits, the year's contribution and deduction), the $10 and
  $361.75 of the $5,000 bearing the pay's deductions, and the pay deposits nil.
- The bonus's period pay: I $5,010, F $4,638.25, F5A $48.75 (within s. 100(3)'s $4,961.25), regular remuneration
  $323.00. Its CPP $154.70 (F5B $26.00) and EI $42.38 as above.
- Federal, s. 103(2): s. 102 on $323.00 + ($2,600 − $26.00) ÷ 26 = $422.00 a period, $10,972 a year, under the personal
  credits, less s. 102 on $323.00: nil.
- Ontario (T4127): A with the bonus 26 × $323.00 + $2,574 = $10,972, past $5,000, so not the 15% rule; under the basic
  personal amount with and without the bonus: nil.
- So nothing is withheld in the year (its $130.00 was the bonus's on an A of $2,574, which took February 27's regular
  remuneration as nil); the bonus deposits $2,600 − $154.70 − $42.38 = $2,402.92. The other 25 pays each deduct EI 1.63%
  × $10 = $0.16 (CPP none, under their share of the exemption) and deposit $9.84: the chequing account takes 25 ×
  $9.84 + $2,402.92 = $2,648.92 in 2026.

2026-11-21, each directed line deducted whole or not at all (docs/model/payroll.md, Conventions; Income Tax Regulations
s. 100(3): what's deducted of a directed deduction is the employer's, no Act sizing it). The plan leaves it to that
rule, so February 27's F, the RRSP pay's $5,000, is deducted only where the cash bears it with the CPP, EI and tax:
$5,000 + $290.09 + $81.66 is past the pay's $5,010 before any tax, so none is, and nothing goes into the RRSP (its
deposits, contribution and deduction nil; the room stays $20,000). The $5,010 is withheld on whole, and its net pay goes
to the salary's account, chequing, with the bonus's and the other pays'. What's checked by hand is that, and where the
money goes; the pay's and the bonus's withholding are now the payroll calculator's on a $5,010 pay (its model compares
them), so regression here: the chequing account takes $4,903.28 in 2026, the pays' net pays together (25 × $9.84,
February 27's and the bonus's). The s. 100(3) deeming of a payment below nil that the first check worked no longer
arises: F is deducted only where the cash bears it, so F + F5A never passes I.
