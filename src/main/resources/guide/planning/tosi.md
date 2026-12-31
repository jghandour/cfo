---
title: "TOSI: dividends to family members"
order: 18
---

Dividends from a private corporation to family members of someone active in the business are "split income", taxed at
the top rate (about {source "the top federal and Ontario rates": 53.5%} in Ontario) with only the dividend tax credit,
unless an exclusion applies. Owning shares isn't one. The ones that matter:

- **Excluded business:** the person worked in the business (or a related one) regularly, continuously and substantially,
  about 20 hours a week, in the year or any five earlier years. Retiring doesn't end it.
- **Spouse of an owner 65 or older:** from the year the active owner turns 65, the spouse's dividends are exempt if they
  would have been for the owner. A married spouse stays one until the divorce, living apart or not; a common-law partner
  until the separation; a dividend paid after the union ends doesn't take it. From the year the owner dies, the spouse's
  dividends are exempt if they would have been for the owner in the owner's last year, whatever the owner's age. A
  spouse living apart at a year's end isn't related to the owner for that year (the spouse's family still is), so isn't
  one whose part of a corporation makes its business a related business.
- **Excluded shares** (25 and older): at least {source "ITA s. 120.4(1), excluded shares": 10%} of the votes and value
  directly, in a corporation earning less than {source "ITA s. 120.4(1), excluded shares": 90%} of its business income
  from services and not mostly from a related business. Consulting and holding companies living off one usually fail.
- **Reasonable return** (25 and older) for work or capital contributed: a judgement call.
- **No family business that year** (18 and older): once the operating company stops for good (a closing, or its business
  income ending) and the holding company only invests, its dividends to the spouse and adult children are exempt from
  the next calendar year. A pause between contracts isn't an end, and a holding company whose investing is itself a
  business (managed actively enough to be one) still carries one on: tick *Investing is a business* in its details. Only
  the plan's corporations count as family businesses. Not covered: a relative's own business, or a corporation outside
  the plan.

Under 18 nearly everything is caught; from 18 to 24 almost only excluded business helps. In the plan, mark who is
*Active*; their spouse is exempt from the year they turn 65, and everyone 18 or older from the year after the
corporation and those it holds have no business income left, and in a year no relative of theirs owns
{source "ITA s. 120.4(1), related business": 10%} or more of the value of the corporation with the business, directly or
through one holding it, or works in its business. Someone who works in a corporation's business without holding its
shares is listed in the person's *Works in the business of* (Household, advanced): their relatives' dividends from it
are then from a related business. A person's *Hours worked* list gives the hours a week, on average, in each
corporation's business by year, earlier years too (in place of *Active* for those years:
{source "ITA s. 120.4(1.1)(a)": 20} or more is active; a year it gives none for counts as one worked only where the
business runs that year and the shares are marked *Active*, and the years before the plan from 18, where the business
ran then: from its start, one starting in the plan's first year taken as already running). In a corporation's details,
*Work out its holders' excluded shares* takes its two facts (whether {source "ITA s. 120.4(1), excluded shares": 90%} or
more of its business income is from services, whether it's a professional corporation): then each holder's excluded
shares are worked out from their votes and value, and *TOSI excl.* isn't read for it. Otherwise mark *TOSI excl.* only
for an exclusion your accountant has confirmed. Dividends for spending and top-ups are never paid to anyone TOSI would
catch; a dividend you set in such a year is flagged and taxed as split income (top federal
{ref tax/personal/{year}/federal.json:brackets[4].rate as=percent} and Ontario
{ref tax/personal/{year}/on.json:brackets[4].rate as=percent} less the dividend tax credit, no other credits). Sources:
CRA's
[guidance on the split income rules for adults](https://www.canada.ca/en/revenue-agency/programs/about-canada-revenue-agency-cra/federal-government-budgets/income-sprinkling/guidance-split-income-rules-adults.html);
the [Income Tax Act, s. 120.4](https://laws-lois.justice.gc.ca/eng/acts/I-3.3/section-120.4.html).

## Fields

- `Corporation.Shareholder.activeInBusiness`: they are actively engaged in the business on a regular basis, so their
  dividends are free of TOSI (excluded business), and so are their spouse's from the year they turn 65.
- `Corporation.Shareholder.tosiExcluded`: their shares are excluded shares, or the dividends a reasonable return, as
  confirmed by an accountant.
- `Corporation.ExcludedSharesFacts.servicesIncome`: {source "ITA s. 120.4(1) excluded shares (a)(i)": 90%} or more of
  its business income was from the provision of services.
- `Corporation.ExcludedSharesFacts.professionalCorporation`: it is a professional corporation.
