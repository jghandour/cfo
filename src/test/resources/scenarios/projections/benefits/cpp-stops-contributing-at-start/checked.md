Checked by hand when added (2026-11-11), from the CPP Act s. 2(2), 8(1), 12(1)(c), 12(1.1)(b), 17(b), 17.1(b), 19(b),
(d) and 59.1 and the CPP Regulations s. 5 (src/test/resources/law/), before the engine ran: an election to stop
contributing made in the month the pension starts. CppRequestsTest#theMappedRequestGivesWhatTheProjectionPays compares
the page's request from it, election included, with what the projection pays.

Alex (born March 15, 1961) works at $4,000 a month to December 2026 and takes the CPP at 65, Service Canada's estimate
$12,000 a year at 65. No inflation or wage growth.

- 65 is reached at the beginning of April 2026, the month after the birthday's (s. 2(2)), so the pension is first paid
  for April: $12,000 ÷ 12 = $1,000.00 a month, $9,000.00 for April to December.
- The election (CPT30, `stopsContributing`) is made in the first month Alex is both 65 and receiving the pension (s.
  12(1)(c)(i)): April 2026. It has effect from May 1 (s. 12(1.1)(b)), so the pay received in January to April is
  contributory salary and wages (January to March before 65, April before the election has effect) and May's to
  December's isn't (s. 12(1)(c)): $16,000.00.
- 2026's maximums are those of "the number of months in the year before the election is made" (s. 17(b), 17.1(b)):
  January to March, 3 of 12, the April pay kept counted in no month's maximum (as cpp-stops-contributing's January):
  $74,600 × 3/12 = $18,650.00 and $85,000 × 3/12 = $21,250.00. The basic exemption is s. 19(d)'s, the year the pension
  becomes payable, "despite paragraphs (a) to (c)" (19(b) gives the same 3 months): $3,500 × 3/12 = $875.00, not
  increased, the $16,000.00 not exceeding $18,650.00.
- The pays (Regulations s. 5): January to April, ($4,000 − $291.66) × 5.95% = $220.65 each, $882.60 in the T4's box 16;
  none from May. Its first additional part, box 16 × 1/5.95 = $148.34 ($148.336), the base $734.26.
- The return (s. 8(1)): ($16,000.00 − $875.00) × 5.95% = $899.94 required ($899.9375), more than the pays deducted, so
  it claims what they deducted (Schedule 8 Part 3) and refunds nothing: line 22215 (ITA s. 60(e.1)) the first additional
  part, line 30800 the base. No second additional contributions: the pay is under the prorated YMPE.
- The post-retirement benefit for 2026 (s. 59.1(2), (4), (6)): in the year the pension becomes payable A is the year's
  contributory salary and wages less the YMPE × the months before the pension ÷ 12, $16,000.00 − $18,650.00, nil, and
  less the YAMPE's $21,250.00, nil: none is paid from 2027.

The pension from 2027 ($1,000.00 a month), EI, the tax and the cash are regression values, not checked here.

Worked after the engine ran, one figure: the first additional part was first worked pay by pay, as T4127's F5 splits
each pay's C for withholding (C × 0.0100/0.0595: $220.65 → $37.08, $148.32 for the four). The return splits the year's
total instead: the T4's box 16 holds the base and first additional contributions together ("includes base CPP
contributions ... and first additional CPP contributions", forms/t4-2026.txt), and Schedule 8's Part 3 (line 9) takes
box 16's base part at 4.95/5.95 of it, the rest first additional: $882.60 × 1/5.95 = $148.34, the engine's figure
(DefaultPayrollDeductionCalculator.onReturn). Schedule 8 isn't among the stored forms; its line is as the engine cites
it. Everything else above was as worked.
