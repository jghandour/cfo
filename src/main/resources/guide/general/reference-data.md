---
title: "Reference data"
order: 7
operations:
  - names
  - reference-tables
  - sources
  - guide
  - guide-sections
---

Tax rates, thresholds and benefit tables come from CRA, ESDC, OSFI and the province, a file per table and year, each
saying how far it's been checked against its source. When a result used one not yet fully verified, or a year with no
table of its own (a later year grows the latest one with inflation), a badge in the header says so; click it for which.

Only Ontario's provincial rules are in so far: its income tax and payroll withholding, child benefit, sales tax credit,
GIS supplement, probate, corporate tax, Employer Health Tax and HST. The engine picks each by province (a person's
province of residence, a corporation's own), so another province is its rules added. Each person and corporation in the
plan, and each calculator, has a *Province*: the choices are the provinces whose rules are in (Ontario so far), Ontario
until one is chosen. One a plan leaves unchosen is derived: a person lives where their spouse does, a corporation is
where most of its votes' holders live. A person's province is where they live throughout the plan; moving isn't modelled
on the page.
