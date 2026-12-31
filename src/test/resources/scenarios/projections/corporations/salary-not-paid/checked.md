Checked by hand when added (2026-10-24).

Alex works for OpCo (theirs, $30,000 of cash, no income) and is owed a $60,000 salary on December 15, 2026; EI-exempt;
no returns or inflation; they die in 2027. An employer pays a salary only as far as it can pay all of it: the net pay,
and the withholdings and its own CPP, which it holds in trust until remitted (ITA s. 227(4)).

- Asked $60,000, OpCo's cost would be $63,361.75 (its CPP 5.95% × ($60,000 − $3,500) = $3,361.75; cpp/2026.json, CPP s.
  9): it can pay $30,000 ÷ $63,361.75 of it, $28,408.31. Its CPP on that is 5.95% × ($28,408.31 − $3,500) = $1,482.04,
  so the pay costs it $29,890.35 and $109.65 is left (the basic exemption makes the smaller pay's CPP proportionally
  less): no shortfall.
- The $31,591.69 not paid isn't Alex's income (ITA s. 5) or OpCo's deduction: SALARY_NOT_PAID. It's still owed, which
  the plan doesn't carry, and a plan that doesn't pay a salary it owes isn't one Optimize counts.
- Alex receives $28,408.31 less their CPP $1,482.04 and $2,260.10 withheld: $24,666.17 in 2026. Their tax is $1,556.26
  (the tax calculator), so $703.83 comes back in 2027 with $717.50 of sales tax credits: $26,087.50. OpCo keeps its
  $109.65 once the $5,224.18 of remittances are paid in January.

To heirs $26,197.15 (their $26,087.50 and OpCo's $109.65).

2026-10-24, later: a salary not paid is owed, asked again (after the last pay, each December 31 while the person lives)
and off the corporation's net assets. OpCo's 2026 pay is as above; the $31,591.69 it couldn't pay is owed at both year
ends (salariesOwing; net assets $109.65 − $31,591.69 = −$31,482.04), and never paid: on December 31, 2026 the round that
first asked found the year's CPP on the larger pays took all it had free (the pays' withholdings are held in trust until
remitted, ITA s. 227(4)), and an attempt found nothing isn't asked again, so its $109.65 stays; and December 31, 2027,
Alex's death, the same. No shortfall now (the remittances are kept back). To heirs $26,087.50: OpCo's shares are worth
nothing, owing more than it holds (the estate's claim on the salary owed isn't modelled).

2026-10-24, later: the salary owed at Alex's death is a right or thing (ITA s. 70(2)): the $31,591.69 is employment
income on the 2027 final return, without CPP or EI: tax $2,273.86 (the tax calculator, a final return), paid at the year
end. Chequing $24,666.17 + $1,421.33 − $2,273.86 = $23,813.64, to heirs the same (OpCo's shares worth nothing).

2026-10-30, a pay in cents: the $28,408.31 paid was $30,000 × $60,000 ÷ $63,361.75 = $28,408.3063 unrounded, its CPP
5.95% × $24,908.3063 = $1,482.0442, so the pay's parts as shown didn't add up: $28,408.31 − $1,482.04 − $2,260.09 =
$24,666.18 against the $24,666.17 deposited, as though $2,260.10 were withheld (the year's taxWithheld, T4127 to the
cent through the payroll calculator, was $2,260.09 throughout). A payment is in cents: the cap is now the cents its
payer can pay of it, rounded down, $28,408.30. Its CPP 5.95% × $24,908.30 = $1,482.04385 each side, so OpCo's cost
$29,890.34 (payroll, the loss) and $109.66 left; the withholding on $28,408.30 is $2,260.09 (T4127, the change of
$0.0063 moves it by a fifth of a cent); deposited $28,408.30 − $1,482.04385 − $2,260.09 = $24,666.17, which the pay's
parts as shown now give. Owed $31,591.70 (the warning, salariesOwing; net assets $109.66 − $31,591.70 = −$31,482.04).
Net income $28,408.30 − $249.08 (1% × $24,908.30) = $28,159.22; the tax, $1,556.26, and the refund, $703.83, the same;
RRSP room 18% × $28,408.30 = $5,113.49. 2027's rights or things $31,591.70, its tax $2,273.86 the same. The net worth's
combined and total a cent lower (−$6,112.05, −$7,668.41), OpCo's shares worth nothing as before. The remittance is
$5,224.18 (the CPP's exact $1,482.04385 twice and $2,260.09), a cent over its parts as shown: the year's CPP is the CPP
Act's annual figure, not T4127's per-pay cents (docs/roadmap.md).

2026-10-30, CPP and EI pay by pay: each employer's pays deduct CPP and EI as T4127 and the CPP Regulations (s. 5(2),
(5)) give them, each to the cent, and the return claims the year's figure (Schedule 8 Part 3), refunding what was
deducted past it (CPP Act s. 8(3), 38(1); T1 line 44800; EI by T2204, line 45000, when more than $1). Worked here by a
script of its own from T4127 and the CPP Regulations, not the engine's output. December 31, 2026's attempt at the salary
owed is arrears: no share of the exemption (CPP Regulations s. 5(3)), its CPP 5.95% of it each side, so OpCo's $109.66
free pays $109.66 ÷ 1.0595 = $103.50 of it (its CPP $6.16 each side), where the year's CPP on all of Alex's pay left it
nothing. 2026: salary $28,408.30 + $103.50 = $28,511.80 (OpCo's payroll $30,000, its loss the same), CPP deducted
$1,482.04 + $6.16 = $1,488.20, $0.0021 short of the year's 5.95% × $25,011.80 = $1,488.2021, so the return claims what
was deducted (Schedule 8 Part 3b: the enhanced deduction $1,488.20 ÷ 5.95 = $250.12); the arrears' tax by T4127's
low-income rate, 15% × $103.50 = $15.53 (non-periodic.json: the year's income with it from this employer's pay, $103.50
alone, under $5,000). Deposited $24,666.17 + $103.50 − $6.16 − $15.53 = $24,747.98; owed $31,488.20; the remittances due
in January $5,252.02. The return's tax (the tax calculator) $1,569.89, $705.73 back. 2027's rights or things $31,488.20.

2026-10-30, later, the arrears' withholding (Income Tax Regulations s. 103, read at Justice Laws): the flat rate is only
for an employee whose total remuneration from the employer, the payment included, may reasonably be expected not to
exceed $5,000 in the year (s. 103(1)); OpCo's 2026 is $28,511.80. Above it, s. 103(2) withholds s. 102's tax on the
period's regular remuneration plus the payment over the year's pay periods, less s. 102's on the regular remuneration
alone, times the pay periods: December 31's has no regular remuneration and P = 1, so s. 102 on $103.50 a year, under
the basic personal amounts: nil (T4127's bonus method with A of nil gives the same). The $15.53 isn't withheld: 2026's
taxWithheld $2,260.09, the deposit $24,763.51, and the refund $15.53 less ($690.20).

2026-10-30, each jurisdiction's flat rate by its own test (PayrollModelComparisonTest): the federal part by the
remuneration expected (s. 103(1), $28,511.80: the bonus method's federal part, nil, as above), Ontario's by T4127's A
with the payment (O. Reg. 138/17 s. 2): December 31's arrears alone, A = $103.50 less its F5B ($6.16 × 0.01/0.0595 =
$1.04) = $102.46, at most $5,000, so 5% × $103.50 = $5.175, $5.18 withheld. 2026's deposit $24,763.51 − $5.18 =
$24,758.33, OpCo's January remittances $5,236.49 + $5.18 = $5,241.67 (its cash and payrollRemittancesOwing at the year
end), taxWithheld $2,265.27 and the refund $5.18 more.

2026-11-01: engine.tables adds PAYROLL_REMUNERATION_RANGES, the Income Tax Regulations' Schedule I the federal
withholding now reads (ss. 102, 106); no figure moves.

2026-11-07, Ontario's part of a bonus with no regular pay (T4127's bonus method, "If I = 0, use the most recent I"; O.
Reg. 138/17 s. 2), worked from T4127 before the engine ran: December 31's $103.50 of arrears, passed as a bonus, has no
regular pay in its period, so A takes the most recent I, December 15's $28,408.30 (P = 1, a single pay; that period's
F5A nil). Step 1: A = $28,408.30 + ($103.50 − F5B $1.04) = $28,510.76, over $5,000, so the bonus method, not the 5%;
step 2: A = $28,408.30. Both in the first bracket: T4's difference 5.05% × ($102.46 − K2P's base CPP on the payment,
$6.16 × 4.95%/5.95% = $5.12; EI exempt) = $4.9157; no surtax, no tax reduction (T4 about $779, over 2 × $300), the
health premium $300 either way. $4.92 withheld (was $5.18), the federal part nil as before. 2026's deposit $24,758.59,
taxWithheld $2,265.01, OpCo's remittances owing $5,241.41, the refund $695.12 and 2027's settlement $1,559.02: each
$0.26 the other way.

Unpaid salaries on Schedule 1 (2026-11-07): the corporate tax calculator works s. 78(4) out, so the corporation's
statements accrue the year's salaries ($61,488.20 of business income less, the $31,488.20 not paid in the year expensed)
and Schedule 1 adds back the $31,488.20 still unpaid 180 days after the year end (line 296), to the same net income of
-$30,000 as before. No tax or other figure moves.

2026-11-10, arrears are the pay's `arrears`, not a bonus (Income Tax Regulations s. 103 reaches only "a payment in
respect of a bonus or retroactive increase in remuneration"; s. 102(1) takes the period's remuneration;
PayrollModelComparisonTest): December 31's attempt at the salary owed is a pay of its own, ordinary remuneration with
its monthly share of the basic exemption, $291.66 (CPP Regulations s. 5(2), (5)), more than the $104.14 paid, so it
deducts no CPP, OpCo owes none on it, and it withholds no income tax (under the basic personal amounts, s. 102(1)). By
hand: salary $28,408.30 + $104.14 = $28,512.44; CPP deducted $1,482.04 (the December 15 pay's alone); OpCo's payroll
$28,408.30 + $1,482.04 + $104.14 = $29,994.48; owed $60,000 - $28,512.44 = $31,487.56; remittances owing 2 x $1,482.04 +
$2,260.09 withheld = $5,224.17; net assets $5.52 of OpCo's cash left over - $31,487.56 = -$31,482.04, the figure the
first check had. 2026's personal tax $3,824.86 in all (the tax calculator, worked after the engine ran).

The $104.14 is less than the $109.65 OpCo had free, $5.52 left unpaid: the payment rounds only lower a payment's cap,
and the first round's estimate of what could be paid treated the arrears' CPP as 5.95% of them (fixed 2026-11-10 below).

2026-11-10, the payment rounds raise a salary's cap as well as lower it, worked from the law before the engine ran.
Nothing OpCo pays is free of the December 15 pay: it is the earlier payment, so it takes all OpCo can cover, the arrears
on December 31 only what is left. OpCo's $30,000 covers the pay G and the employer's CPP on it (CPP Act s. 8(1), 5.95%
of G less the $3,500 basic exemption, s. 7(1)): G + 0.0595 (G - 3,500) = 30,000, so G = $30,208.25 / 1.0595 = $28,511.79
(rounded down to the cent); employer CPP 0.0595 x $25,011.79 = $1,488.20; together $30,000.00 to the cent. The arrears
have nothing left to be paid from: salary $28,511.79, CPP deducted $1,488.20, owed $60,000 - $28,511.79 = $31,488.21;
net assets -$31,488.21 and the cent of cash, -$31,488.20. The rounds got there by raising the December 15 cap from the
$28,408.30 the first estimate left (it took the arrears' CPP as 5.95% of them, so it was short of the room by $109.65
once the arrears turned out to owe none), then lowering it to $28,511.79 when the raised pay cost a cent over. That
replaces the previous paragraph's $104.14 of arrears alongside $28,408.30 (salary $28,512.44: $0.65 more than OpCo can
pay in all, the arrears carrying no CPP); it is the cost of the earlier pay, with its CPP, that fills OpCo's cash.
Figures that moved: salariesOwing $31,488.21 (was $31,487.56), net assets and the corporations' -$31,488.20 (was
-$31,482.04), the estate's primary will $93,479.78 (was $93,485.94), after-tax estate $26,313.19 (milestone 2, was
$26,319.01); the rest follows from those, as the engine has it, not worked again by hand.
