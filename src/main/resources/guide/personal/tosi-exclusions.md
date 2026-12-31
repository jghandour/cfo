---
title: "Tax on split income: exclusions"
order: 13
operations:
  - personal-tosi
  - personal-tosi-years
---

A tool only (no page): a year of your taxable dividends (grossed up) from private corporations, and whether each is an
excluded amount (ITA s. 120.4(1)) or split income, taxed at the top rate on T1206. From the year after you turn 17, a
dividend is excluded if it isn't derived from a related business: the *source individuals* (persons related to you, s.
251(2), resident in Canada) don't together own {source "ITA s. 120.4(1), related business": 10%} or more of the value of
a corporation carrying on the business (the payer or one it holds), directly or through the *shareholders* of
corporations holding it, and none is actively engaged in its business on a regular basis; or if each related business it
derives from (the payer's and those of corporations it holds) is an excluded business, one you work in at least 20 hours
a week on average in the part of the year it operates, this year or in any five earlier years, the hours given in that
corporation's *holding*. Where a dividend derives from several businesses, give the part of it derived from each
(*derived from*: a corporation and its part; what they leave derives from no business): each part is then excluded or
not on its own. A part can name any corporation here, a business the payer supplies property or services to among them
(that's derived from it too); left out, the whole dividend is taken as derived from every business of the payer and
those it holds, and from none it supplies. From the year after you turn 24, it's excluded on excluded shares:
{source "ITA s. 120.4(1), excluded shares": 10%} or more of the votes and of the value (where no vote can be cast, or
every share is worth nothing, that's met: nothing is that share of nothing; given as the share classes, each class's
value per share is needed, and a value of nil is read as stated, never one left out), of a corporation that isn't a
professional corporation, earned less than {source "ITA s. 120.4(1), excluded shares": 90%} of its business income from
services and earns all or substantially all of its income from its own business. Give the corporation's *taxation
years*, each by its last day with its gross business income (revenue before expenses, its businesses together) and the
part from services (goods sold apart and a contract's materials aren't; goods used in the services are), and the
{source "ITA s. 120.4(1), excluded shares": 90%} test is worked from the last one ended before the dividend (with none,
the one that includes it); a dividend's *received* day is needed where a taxation year ends before December 31. Without
them, *services income* is the test's result, as you found it. It's also excluded if it would be for your spouse or
common-law partner, who turned 64 before the year, or for a spouse who died, in their last year (a spouse dying this
year: this year, whether the dividend came before the death or after, their hours averaged over the year the business
operates, the weeks after the death at none). Your spouse is the one on the day the dividend is received: a married
spouse is one until the divorce, living apart or not, a common-law partner until the first day of 90 days apart because
of a breakdown. Where a union began or ended in the year, give its *union start date* or *union end date*, each
dividend's *received* day, and anyone else who was your spouse or common-law partner on some day of the year among the
*other spouses*. A spouse not resident in Canada at the year's end (or before their death) has no related business, so
every dividend would be excluded for them. From 17, where a dividend on shares you inherited would be split income
otherwise, the deceased's five years in a business (the year of the death among them, where it's before this one) make
it your excluded business, for all your dividends from it, not only those on the inherited shares; and their age of 24,
if they had reached it, is yours for excluded shares and the reasonable return on the inherited shares. Give the
deceased's facts (*inherited from*) as of the year of the death: their earlier years in each business, and that year's
hours a week over the part of it the business operated, the weeks after the death at none.

Before 24, a dividend on shares you acquired on a parent's death (anyone's, if you're a full-time student or have the
disability amount) is excluded. From 17 to 24 a dividend is excluded up to the *safe harbour*: the year's highest
prescribed rate on what you *contributed* to the business, for the days it was used; and up to the *reasonable return on
arm's length capital* you give. From 24 (or with inherited shares, as above) it's excluded up to the *reasonable return*
you give (having regard to the work, property, risks and payments of you and your related persons in the business). Each
return is its own amount, for the dividends it reaches. Leave either return empty for none. The safe harbour is one
amount for the year, from the contributions given in every related business's corporation, whichever corporation pays
the dividends. The law doesn't say which dividends a return goes to, so they're set for the most excluded, whatever
order the dividends are given in: each corporation's reasonable returns (yours and your spouse's) on its own dividends,
the safe harbour on any, your spouse's only on dividends received while you were together; the dividends are taken by
the day received (then the corporation and the amount), each excluded as far as the returns can go while those before it
keep theirs. Whether a dividend on inherited shares would be split income otherwise is worked with the returns on your
other dividends first, so where the returns can't cover all of them, the inherited shares' rule above applies.

Mark *not resident in Canada* if you weren't at the end of the year (or immediately before your death in it), or, under
17 before the year, *no parent resident in Canada* if neither parent was at any time in it: you're then not a *specified
individual* and nothing is split income. For a spouse who died in an earlier year, give the corporations as they stood
in their last year (*deceased spouse's corporations*); left out, this year's are used.

Not covered: what the tax on split income asks that a household's plan never has, interest on loans to the corporations,
and a relative's business outside the corporations given.

## Fields

- `TosiRequest.year`: the calendar year of the dividends.
- `TosiRequest.Individual.birthDate`: the person's birth date, which sets their age before the year for the exclusions
  that turn on it.
- `TosiRequest.Individual.deathDate`: the day of death of a deceased spouse (needed, before the year: a spouse dying in
  the year is the spouse, or another spouse, with the day) or of the person the shares came from (needed, in or before
  the year; their facts are as of their last year), or of the individual or a spouse dying in the year ("specified
  individual" (a)(i)); empty: alive.
- `TosiRequest.Corporation.carriesOnBusiness`: whether it carries on a business in the year, one its dividends or those
  of a corporation holding it derive from.
- `TosiRequest.TaxationYear.end`: the last day of the taxation year.
- `TosiRequest.TaxationYear.businessIncome`: its gross business income (revenue before expenses, every business of the
  corporation together, no capital gains).
- `TosiRequest.TaxationYear.ownBusinessIncome`: whether all or substantially all of the corporation's income for that
  taxation year was from its own business, not derived from related businesses of others (excluded shares' third test,
  read for the dividends that taxation year's tests apply to); empty: the corporation's *own business income*.
- `TosiRequest.TaxationYear.fromServices`: the part of the business income from the provision of services; goods sold
  apart from the services are not.
- `TosiRequest.Shareholder.value`: the part of the fair market value of all the corporation's issued shares the holder's
  shares have.
- `TosiRequest.Shareholder.fromDate`: the first day they hold these shares; empty: from before the year.
- `TosiRequest.Shareholder.toDate`: the last day they hold them; empty: through the year's end.
- `TosiRequest.Holding.votes`: of the votes at an annual meeting, the part their shares give, immediately before the
  dividend; read where the shareholdings are left out.
- `TosiRequest.Holding.value`: of the fair market value of all the issued shares, the part their shares have; read where
  the shareholdings are left out.
- `TosiRequest.Holding.shareholdings`: the corporation's share classes and who holds them immediately before the
  dividend, worked exactly in place of votes and value: each class voting or not, its issued shares and each share's
  fair market value, needed on every class (a value left out is refused; nil is read as stated).
- `TosiRequest.Holding.reasonableReturnOnArmsLengthCapital`: from 17 to 24 before the year, a reasonable return having
  regard only to their contributions of arm's length capital ((f)(ii)); a judgment the law leaves to the facts, so
  given. Empty: none.
- `TosiRequest.Holding.reasonableReturn`: from 24 before the year, a reasonable return having regard to the work,
  property, risks and amounts paid of them and each source individual ((g)(ii)); given. Empty: none.
- `TosiRequest.Contribution.value`: the fair market value of property contributed in support of the business, when
  contributed.
- `TosiRequest.Contribution.daysUsed`: the days in the year it is used in support of the business and not returned to
  the individual.
- `TosiRequest.Dividend.receivedOn`: the day it is received, in the year, which picks the excluded shares' taxation year
  (the last ended before it) and the spouse whose exclusion it may take (the one whose union holds on it); needed where
  a taxation year ends in the year before December 31 or a spouse's union begins or ends in the year. Empty: any day.
- `TosiRequest.Individual.unionStartDate`: a spouse's: the day they became your spouse or common-law partner, where it's
  in the year (a common-law partner's, the day you'd lived together in a conjugal relationship for 12 months, or became
  parents of a child together); empty: before the year.
- `TosiRequest.Individual.unionEndDate`: a spouse's: the day they ceased to be your spouse or common-law partner, where
  it's in the year: a marriage's divorce (living apart doesn't end one); a common-law partnership's first day apart
  because of a breakdown, once you've lived apart 90 days; empty: through the year, or their death.
- `Shareholding.holderId`: the id of the individual or corporation of the request that holds the shares.
- `Shareholding.shareClassId`: the id of the share class (of the corporation) they hold.
