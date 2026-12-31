Checked by hand 2026-11-11, from the Estate Administration Tax Act, 1998 ss. 2(6.1), 3(1), (2), (5), O. Reg. 310/14 ss.
2, 3(1) and the Legislation Act, 2006 ss. 88, 89(1), before the engine ran (Alex's figures; Sam's, below, were recorded,
not worked).

Alex and Sam are married; Alex dies at the end of 2026 with $150,000 in savings under the will (no growth, no income),
Sam outlives 2026. Alex's estate representative applies for the certificate 90 days after the death
(`probateAppliedDaysAfterDeath`) and it's issued 60 days after that (`probateGrantedDaysAfterApplication`).

- Tax (s. 2(6.1)): ($150,000 − $50,000) / $1,000 × $15 = $1,500 (`estates[0].probate`).
- Paid as the deposit with the application (s. 3(1), (2); applied to the tax on the issuance, s. 3(5)): December 31,
  2026 + 90 days = March 31, 2027 (`probateDeposited`), so it's 2027's (the year rows' `probate`: 2026 nil, 2027
  $1,500), paid from the household's cash-flow account, not 2026's.
- Issued May 30, 2027; the return is due 180 days after (O. Reg. 310/14 s. 3(1)): November 26, 2027, a Friday and no
  holiday (s. 88(2)) (`probateReturnDue`).
- Sam's estate (the last death, 2027, its certificate on the death: Sam's days left out) is reported, not paid
  (docs/model/estates.md): its probate $1,800 and its dates December 31, 2027 and June 28, 2028 recorded.
