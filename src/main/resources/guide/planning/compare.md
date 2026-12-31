---
title: "Compare plans"
order: 30
operations:
  - projections-compare
---

Compares two plans side by side — a baseline (**Plan A**) and a comparison (**Plan B**) — showing nominal and real
deltas across funding status (household shortfall, corporate shortfall, and unsettled solver books), after-tax estate
and amount to heirs, lifetime personal, corporate, trust and death taxes, government benefits (`governmentBenefits` is
gross CPP, OAS, GIS, Allowance and provincial GIS supplement; `oas` is net of OAS recovery tax), spending, shortfall,
lowest taxpayer liquid reserve, and aligned calendar years.

When the two plans span different horizons (such as comparing against a longevity or early-death stress case), every
calendar year present in either plan is included in chronological order. On years where only one plan is active, the
ended side is absent, its cumulative tax holds at its final total, and deltas compare against zero for that year's
flows.

## Fields

- `ProjectionComparator.CompareRequest.baseline`: the baseline plan (Plan A) to compare against.
- `ProjectionComparator.CompareRequest.comparison`: the comparison plan (Plan B) whose deltas are reported relative to
  the baseline (`comparison` minus `baseline`).
