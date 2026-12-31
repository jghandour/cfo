# A spousal RRIF moved mid-year into a RRIF that's paid past its minimum

Checked by hand for 2026: Alex and Sam (both born 1954-01-01, 72 on January 1, 2026; both die at the end of 2027) are a
couple. Sam has a RRIF ($100,000) and a spousal RRIF from Alex ($20,000; Alex paid $8,000 into it in 2025 as a spousal
RRSP), both converted in 2025. Attribution is allowed. Sam's spending takes $6,000 from the RRIF on March 2 and $3,000
on September 1; on June 1 the whole spousal RRIF moves into the RRIF.

- Minimums at 72 (5.40%, Reg. 7308(4)): RRIF $5,400, spousal RRIF $1,080. A RRIF transferring to another RRIF keeps
  what's left of its minimum (ITA s. 146.3(2)(e), (e.1)), and the receiving RRIF becomes a spousal plan (s. 146(1)).
- March 2: $6,000 net ($5,400 within minimum + $600 grossed up at 10% = $666.67): $6,066.67 withdrawn. Not a spousal
  plan yet: Sam's income.
- June 1: the spousal RRIF keeps its $1,080 minimum and transfers $18,920 (`transferredDirectly`); the RRIF becomes
  Alex's spousal plan. December 31 pays the spousal RRIF's $1,080 minimum (Sam's income).
- September 1: $3,000 net, all past the minimum: $3,333.33 withdrawn. Payments to date ($9,400) are $4,000 past the
  RRIF's minimum, so all $3,333.33 attributes to Alex under s. 146.3(5.1) (`SPOUSAL_ATTRIBUTION`). RRIF closes at
  $100,000 − $9,400 + $18,920 = $109,520.
- 2026 income: Alex $3,333.33, Sam $9,400 + $1,080 − $3,333.33 = $7,146.67. Both 72: nil tax.
