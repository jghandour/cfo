Checked by hand when added (2026-11-11), worked from the law before the engine ran: a CPP death benefit an estate pays
on to an heir who isn't the deceased's spouse, and the GIS on it.

gis's Alex (born January 1, 1956, single on $6,000 of CPP and a full OAS pension, no inflation; dies December 31, 2028)
with Sam, Alex's former spouse (married 1990, apart from 2015, divorced January 1, 2016), born January 1, 1956, with
$6,000 a year of CPP from 65 on Service Canada's estimate and no OAS in the plan; Sam dies December 31, 2026.

- Sam's CPP death benefit: Sam received a retirement pension, so not s. 57(1.2)'s $5,000: $2,500 (CPP Act s. 57(1)(b)).
  Divorced, Alex isn't Sam's survivor (s. 42(1): neither married to Sam nor Sam's common-law partner at the death), so
  no survivor's pension. The benefit is paid to Sam's estate (s. 71(1)) in January 2027, its income (ITA s. 56(1)(a.1)).
- Sam's estate has no heir in the plan by the will (no spouse), so by the plan's convention the household's survivor,
  Alex, takes it, and the estate pays the benefit on as it receives it (the owner's convention, docs/model/estates.md):
  paid to Alex in January 2027. The estate's T3 for its first taxation year (2026-12-31 to 2027-12-30): other income
  $2,500 (line 12), less the $2,500 paid to Alex in the year (s. 104(6)(b), s. 104(24): paid), taxable income nil, no
  tax; Alex's T3 slip, box 26 $2,500. Sam's estate row: `cppDeathBenefit` $2,500, its `estateReturn`'s incomeAllocations
  $2,500, totalTax nil.
- Alex includes it for 2027, the year the estate's taxation year ends in (s. 104(13)(a)): other income, T1 line 13000,
  $2,500; income from an interest in the trust, not from any other source (s. 108(5)(a)), so the GIS doesn't leave it
  out as a CPP death benefit (OAS Act s. 2 "income" (c)(ii)). Alex's 2027 net income $6,000 + $9,175.20 (OAS) + $2,500
  + the GIS $4,855.86 (gis's) = $22,531.06; less the GIS (line 25000), taxable $17,675.20, under the basic personal
    amount with the age amount, federal and Ontario: no tax, no health premium (under $20,000).
- The GIS: to June 2028 on 2026's income, gis's: base $715.37 and top-up $93.94 a month. From July 2028 on 2027's
  income, $6,000 + $2,500 = $8,500 (the OAS isn't income for it): the base $965.37 less $1 for each $2 of monthly income
  ($8,500 / 12 = $708.33, down to a multiple of $2, $708, s. 12(5)): $965.37 - $354 = $611.37; the top-up $176.94 less
  25% of the monthly income over $2,000 a year ($6,500 / 12 = $541.67, down to a multiple of $4, $540, s. 12.1(2)):
  $176.94 - $135 = $41.94. 2028: base 6 x $715.37 + 6 x $611.37 = $7,960.44 (gis's $8,584.44 less $624.00), top-up 6 x
  $93.94 + 6 x $41.94 = $815.28 (gis's $1,127.28 less $312.00). No GAINS (the income is past it). 2028's tax nil
  (taxable $6,000 + $9,177.48).

Before, nobody in the plan received the benefit (only a spouse was paid it). The sales tax credits, Sam's own flows and
the chequing and estates they reach are regression values, not checked here.

The engine then ran and agreed on every figure checked here.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p1.nominal.gis.total`
4855.86 -> 4862.76; `years[year=2027].household.taxes.p1.nominal.netIncome` 22531.06 -> 22711.36;
`years[year=2027].household.taxes.p1.nominal.taxableIncome` 17675.2 -> 17848.6;
`years[year=2028].household.governmentPensions.p1.nominal.gis.base` 7960.44 -> 7936.08;
`years[year=2028].household.governmentPensions.p1.nominal.gis.topUp` 815.28 -> 799.44.
