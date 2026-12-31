# Employer Health Tax instalments due before the plan's start

Checked by hand when added (2026-11-07), against Ontario's Employer Health Tax Act ss. 2(2), 2.1(2), 3(1) para. 2 and
R.R.O. 1990, Reg. 319 s. 2 (stored in src/test/resources/law; `payroll/payroll-tax/on.json`), before the engine ran.

The plan starts July 1, 2027. OpCo, associated with no other employer, has paid Alex $250,000 on the 20th of each month
since January 20, 2027 (EI exempt), through December: $3,000,000 in the year, six of the pays before the start. No
inflation.

- The year's total Ontario remuneration is all of it, the pays before the start included: s. 2(2) taxes what's "paid by
  the employer during the year". $3,000,000, under the $5,000,000 past which there's no exemption, so the $1,000,000
  exemption (s. 2.1(2)); over $400,000, the rate 1.95% (s. 2(2)(c)): 1.95% × $2,000,000 = $39,000 (`payrollTax`).
- Over $1,200,000 (s. 3(1) para. 2), it's paid by monthly instalments on what the year's pay so far is over the
  exemption, from the month that passes the threshold: May's pay brings it to $1,250,000, so 1.95% × $250,000 = $4,875
  due June 15, 2027; each later month adds $250,000, so $4,875 each, due the 15th of the next month (a day on one of
  Ontario's holidays the next that isn't: August 15 is a Sunday, so August 16; January 15, 2028 is a Saturday, which
  isn't one, Legislation Act, 2006 s. 88). Eight instalments, $39,000: no balance on the return.
- June 15's $4,875 is due before the plan's start, so it was paid before it, out of what the corporation had then; the
  opening cash is what's left after it. It isn't booked again: `payrollTaxInstalmentsBeforeStart` reports it, as
  `taxInstalmentsBeforeStart` does a tax instalment's.
- Booked in 2027: July's to December's instalments, six of $4,875, $29,250; December's pay's instalment, $4,875, due
  January 15, 2028, is owed at the year's end (in `payrollRemittancesOwing`, with December's pay's remittance) and paid
  in 2028.

Not checked by hand: the payroll deductions and their remittances, Alex's tax and the corporation's income tax.
