Checked by hand when added (2026-10-25).

Alex turns 70 on June 15, 2026 and earns $5,000 a month all year (no CPP pension of his own in the plan). CPP
contributions stop after the month of the 70th birthday (CPP Act ss. 12, 17, 19; T4001): January to June's $30,000 is
pensionable, and the basic exemption and the maximums are prorated by those 6 months.

- CPP (`cpp/2026.json`; CPP Act ss. 8(1), 8(1.1), 18): exemption $3,500 × 6/12 = $1,750, YMPE $74,600 × 6/12 = $37,300
  (not reached): base 4.95% × $28,250 = $1,398.38, first additional 1% × $28,250 = $282.50 (deducted, line 22215); no
  second additional. EI on all of it (`ei/2026.json`): 1.63% × $60,000 = $978.
- Federal (`tax/personal/2026/federal.json`): net income $60,000 − $282.50 = $59,717.50. 14% × $58,523 + 20.5% ×
  $1,194.50 = $8,438.09, less 14% × ($16,452 + age $9,208 − 15% × ($59,717.50 − $46,432) = $7,215.18 + CPP $1,398.38 +
  EI $978 + employment $1,501 = $27,544.56): $4,581.85.
- Ontario (`tax/personal/2026/on.json`): 5.05% × $53,891 + 9.15% × $5,826.50 = $2,721.50 + $533.12, less 5.05% ×
  ($12,989 + age $6,342 − 15% × ($59,717.50 − $47,210) = $4,465.88 + $1,398.38 + $978): $2,253.14; the health premium
  $600.

Under the rule as it was (the age reached in the year), being 70 in 2026 meant no CPP at all.
