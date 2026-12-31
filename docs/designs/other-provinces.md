# Other provinces

What a second province's rules would take, and every gap that waits on one. Not started: Ontario's are the only rules
in, and a request naming another province is refused on its field (docs/model/README.md, Scope). It replaces the
roadmap's "Other provinces" section (moved here 2026-12-10; the Backlog's entry links here). A gap found later that only
a second province can settle (AGENTS.md, Provinces) is added here, under the part it belongs to, not to the roadmap.

## Today

Each area takes a province's rules as a strategy from its `ByProvince` registry (personal tax and withholding, the child
benefit, sales tax credit and GIS top-up, probate, corporate tax, the payroll tax, HST, life insurance), so a province
is its reference files and an implementation of each. `ByProvince.get` throws for a province with no strategy
registered: the engine never falls back to another's. A taxpayer's province already follows their residences, as of
December 31.

Shared code names no province's rules, tables, forms or statutes (`ProvincialRulesTest`), so a province is added by
adding its own `<Province>*` strategies, records, reference files and bean configs, never by editing shared code.

## Sources

TaxTips' rate tables (taxtips.ca/smallbusiness/corporatetax/corporate-tax-rates-2026.htm,
taxtips.ca/marginal-tax-rates-in-canada.htm) are the index and cross-check; values come from each province's budget and
CRA's forms.

## What each province adds

- Personal tax, the large part: tables, credits, surtaxes, premiums and reductions; payroll's tax tables, credits and
  payroll tax.
- Corporate tax (a corporation by the province of its permanent establishment, which can differ from its holders'): the
  seam is built (`ProvincialCorporateTax`, `ProvincialPartI`, `OntarioCorporateTax`); each province adds its tables and
  its implementation.
- Locked-in rules beyond Ontario's and the federal ones.
- The other registries' strategies (the child benefit, sales tax credit and GIS top-up, probate, HST, life insurance),
  each with its reference files.

## Between provinces

What one province alone can't show: a person or a corporation that reaches two.

- A province's unused tuition credits across a move (`provincialTuitionCarriedForward`, carried by person in
  `HouseholdTax`): Ontario's are deemed nil once the person isn't resident in Ontario at a year's end (Taxation Act,
  2007 s. 8 para. 13.1), and the new province's own rule decides what it carries. Today `CarryForwards` carries the
  amount less the year's claim straight to the next year; with one province the carry can't cross one. The fix is a
  question the provincial tax strategy answers (what it carries in, given where the person lived the December 31
  before), Ontario's answering nil.
- A corporation with permanent establishments in more than one province: its taxable income allocated among them by
  salaries and gross revenue (Reg. 402(3), T2 Schedule 5 Part 1), each province's tax on its share; today one province
  takes it all (Reg. 402(1)).
- A wound-up subsidiary's provincial first instalment base is given under its own province's Act, its own subsidiaries'
  parts under that Act in it (the corporate tax calculator's response, `payments.provincialBase`; the opening's
  `woundUpSubsidiaries[].provincialFirstInstalmentBase`), and a parent of another province reads it whole as nil (Reg.
  402(1)), so what its subsidiaries of the parent's province add under the parent's Act (Reg. 5301(6)(a), (c)) is lost.
  The response would give the base under each province's Act it reaches.
- Real estate in another province, which passes under the will but isn't in the value of the estate here: that
  province's probate on it, under its own grant (an ancillary one where the deceased lived elsewhere).

## With the second province

Small steps that have nothing to attach to until a second province's code exists.

- A province with no tax on payroll registers a `ProvincialPayrollTax` that taxes nothing, from its own bean config as
  `OntarioPayrollBeanConfig` registers Ontario's (`ByProvince` throws for a province with none registered).
- A scenario for each derivation and warning that can't show yet: a person placed by their spouse and a corporation by
  its votes' holders in another province, `PROVINCE_ASSUMED` (a guess against another province in the plan, holders in
  two), a salary withheld where its corporation is rather than where its earner lives.
- The payroll tax's shared shape checked against the second province's: `PayrollTax` (one `rate`, one `exemption`,
  groups that allocate one exemption) and `PayrollRequest.PayrollTaxFacts` (`eligible`, `establishmentDays`,
  `ceasedEstablishment`, the remuneration estimates an instalment rate reads) are the Employer Health Tax's; a province
  with rate tiers or bands of exemption takes its own record for them (the `_type` is already the province's), the facts
  only one province's tax asks moved to a part typed by province, as the sales tax credits' residence is.
- The guide's sections that state Ontario's rules in shared prose (personal tax, the children's and sales tax credits',
  probate, the people's and corporations') keyed by province, the renderer picking the offered provinces' parts:
  docs/ui.md keeps a province's rates and dates in the guide, which today has one province to keep.
- A check that two-letter codes such as NS, PE, NT, YT don't appear as ordinary text in messages, MCP descriptions or
  JSON names in shared code (`ProvincialRulesTest` fails loudly on one; decide then whether it's a leak).
- HST quick-method published examples pending under `published/hst`: RC4058's ABC Shoe Store (an Alberta quarter) and Al
  and Bob's Lumber Yard (Ontario sales mixed with Manitoba's in a quarter's return); no published example with figures
  for Ontario alone was found.

## Quebec

A design of its own before its rules: its own return (TP-1, Revenu Québec, not collected by CRA with the T1), QPP in
place of CPP, QPIP in place of part of EI, QST in place of HST, and the federal abatement for its residents (s. 120(2));
today every province's tax is on CRA's return and everyone pays CPP and EI.
