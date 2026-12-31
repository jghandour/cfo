---
title: "Corporate attribution"
order: 11
operations:
  - personal-corporate-attribution
  - personal-corporate-attribution-years
---

A tool only (no page): a year of a transfer or loan you made to a corporation, where one of its main purposes may
reasonably be to reduce your income and benefit a designated person (your spouse, a child under 18), who is a specified
shareholder of it (ITA s. 74.4(2)). The *periods* are those in the year throughout which you're resident in Canada and
the corporation isn't a small business corporation, each with its *prescribed rate* (Reg. 4301(c), set by quarter); only
their days after the transfer count. A *transfer* gives its *date*, the property's *fair market value* then, the
*consideration* you received for it other than excluded consideration (debt, shares or a right to either, s. 74.4(1)),
and each *exchange*: what you received since for that excluded consideration (a redemption of the shares, say), on its
date, at its value, and whether it's excluded consideration itself. A *loan* gives each *advance* (its date and
principal amount) and each *repayment*. The outstanding amount on a day is the value less the consideration and what was
received before it, or what was lent before it less what was repaid, never below nil (s. 74.4(3)); each receipt or
advance counts from the day after it. Each of the *persons* it may benefit gives their *birth date*, the *spouse
periods* in the year they're your spouse or common-law partner, the *living apart periods* you live separate and apart
because your marriage or common-law partnership broke down, whether they deal with you *at arm's length* and whether
they're your *niece or nephew*: a designated person is your spouse, but not while you live apart (no amount is included
in respect of them then, s. 74.5(4)), or someone under {source "ITA s. 74.5(5)(b)": 18} who doesn't deal with you at
arm's length or is your niece or nephew (s. 74.5(5)). Each person gives the *shares owned*, at a time in the year, of
each class of the corporation or of a corporation related to it that isn't a small business corporation, directly or
indirectly (a trust's in proportion to the value of their interest in it, or all of them where their share is at the
trustees' discretion), with the class's issued shares then: owning
{source "ITA s. 248(1) \"specified shareholder\"": 10%} of a class at any time in the year makes them a specified
shareholder in the year (s. 248(1)), and the rule applies on a day only with one of them a designated person then. The
interest at the prescribed rates on the outstanding amount is reduced by the interest you received on it, the taxable
dividends (each *eligible* or *non-eligible*, T5 box 24 or box 10, grossed up at the year's rate, s. 82(1)(b)) you
received on the shares you took for it but those deemed by s. 84, and, for each such designated person who is a
specified individual, the taxable dividends they received from the benefit that are in their split income. What's left
is interest you're deemed to receive (T1 line 12100).

Not covered: the facts the caller settles, and a dividend from a corporation that isn't one of the household's
Canadian-controlled private corporations.

## Fields

- `CorporateAttributionRequest.year`: the calendar year the attribution is worked out for.
- `CorporateAttributionRequest.Period.startDate`: the first day of a period of the year in which the individual is
  resident in Canada and the corporation is not a small business corporation.
- `CorporateAttributionRequest.Period.endDate`: the last day of that period, included.
- `CorporateAttributionRequest.Transfer.date`: the day of the transfer of property; the outstanding amount counts from
  the day after.
- `CorporateAttributionRequest.Advance.date`: the day money or property was lent; it is outstanding from the day after.
- `CorporateAttributionRequest.Receipt.date`: the day consideration or a repayment was received; it reduces the
  outstanding amount from the day after.
- `CorporateAttributionRequest.Receipt.fairMarketValue`: the fair market value of what was received, at the time of
  receipt (s. 74.4(3)(a)(ii), (b)).
- `CorporateAttributionRequest.Receipt.excludedConsideration`: whether what was received is excluded consideration
  (indebtedness, a share of a corporation's capital stock or a right to either, s. 74.4(1)); if so it reduces nothing.
- `CorporateAttributionRequest.Dividend.amount`: the dividend paid, before the gross-up: the T5's actual amount (box 24
  eligible, box 10 other).
- `CorporateAttributionRequest.Dividend.type`: eligible (T5 box 24) or other than eligible (box 10); the calculator
  grosses it up at the year's rate (s. 82(1)(b)).
- `CorporateAttributionRequest.Dividend.deemedBySection84`: whether it is deemed received by s. 84 (a redemption of the
  shares, say), so that it is not a dividend that para. (f) counts.
- `CorporateAttributionRequest.Person.birthDate`: the person's birth date, which makes them under 18 (s. 74.5(5)(b)) and
  decides whether they were 17 before the year ("specified individual" (b)).
- `CorporateAttributionRequest.Dates.startDate`: the first day of a span of days, included.
- `CorporateAttributionRequest.Dates.endDate`: the last day of the span, included.
- `CorporateAttributionRequest.SharesOwned.owned`: the shares of the class the person owns, directly or indirectly, at a
  time in the year, as s. 74.4(2)(a) reads "specified shareholder".
- `CorporateAttributionRequest.SharesOwned.issued`: the class's issued shares at that time; owning at least the share of
  it that s. 248(1) "specified shareholder" names makes the person one.
