package com.jagsits.financial.personal.tosi;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.DECEASED_SPOUSE;
import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.EXCLUDED_BUSINESS;
import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.EXCLUDED_SHARES;
import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.REASONABLE_RETURN;
import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.REASONABLE_RETURN_ON_ARMS_LENGTH_CAPITAL;
import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.SPOUSE_AGED_64;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.ALEX;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.SAM;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.owner;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.personal.tosi.TosiResponse.Exclusion;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The TOSI exclusions at whole cases worked by hand from the law before the engine ran, each with its working: ITA s.
 * 120.4(1) "excluded amount", "excluded business", "excluded shares", "related business", (1.1)(b) on property acquired
 * on a death and (1.1)(c) on a spouse's amounts, and how the returns are set for the most excluded (docs/model/tosi.md,
 * Conventions). Each asserts, of each dividend, whether it is wholly excluded, its excluded amount and its exclusion,
 * and the split income (T1206 line 68330). Every case is calculated with its dividends in every order as well, each
 * giving the same answer: the returns are set for the most excluded, not by the request's order.
 */
class TosiWorkedExamplesTest implements WithAssertions {

    private static final PersonId KIM = PersonId.of("kim");
    private static final PersonId JAMIE = PersonId.of("jamie");

    // "related business" and the individual's own exclusions

    /**
     * Alex, 29 before 2026, receives a $10,000 dividend from Opco, whose business no one works in. Alex's sibling Kim
     * and parent Jamie, both resident and related to Alex (s. 251(2)), each own 6% of the value of Opco's shares; Pat,
     * unrelated, 83%; Alex 5%. "related business" (c), 0.1A ≤ B + C, B the shares owned by "a source individual": every
     * source individual's together, 6% + 6% = 12%, so Opco's business is related. (e)(i) fails; (e)(ii) fails (no hours,
     * no earlier years); (g)(i) fails (5% is under "excluded shares" (b)'s 10%); no return, no spouse: not excluded,
     * $10,000 of split income.
     */
    @Test
    void theSourceIndividualsSharesCountTogether() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1996-03-01", KIM, JAMIE)
                        .holdings(List.of(holding("opco", "0.05").build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .shareholders(List.of(
                                owner(ALEX, "0.05"),
                                owner(KIM, "0.06"),
                                owner(JAMIE, "0.06"),
                                owner(PersonId.of("pat"), "0.83")))
                        .build()))
                .dividends(List.of(dividend("opco", "10000").build()))
                .build());

        assertDividends(response).containsExactly(answer(false, "0", null));
        assertThat(response.splitIncome()).isEqualTo(money("10000"));
    }

    /**
     * Alex, 36 before 2026, holds half of Opco, a professional corporation; Kim, Alex's sibling, the other half, so its
     * business is related ("related business" (c)). Alex works no hours in it and gives no reasonable return. Opco pays
     * a $0 dividend and a $1,000 one. Neither is an excluded amount by any paragraph: not (a) (no death), (e)(i) (a
     * related business), (e)(ii) (not engaged), (g)(i) (a professional corporation's shares, "excluded shares"
     * (a)(ii)) nor (g)(ii) (no return); no spouse. The $1,000 is split income: not excluded, $0 excluded, no exclusion.
     * The $0 one has nothing to exclude and no exclusion applies: not excluded, $0, none. Split income $1,000.
     */
    @Test
    void aNilDividendHasNoExclusion() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1990-03-01", KIM)
                        .holdings(List.of(holding("opco", "0.5").build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .professionalCorporation(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(KIM, "0.5")))
                        .build()))
                .dividends(List.of(
                        dividend("opco", "0").build(), dividend("opco", "1000").build()))
                .build());

        assertDividends(response).containsExactly(answer(false, "0", null), answer(false, "0", null));
        assertThat(response.splitIncome()).isEqualTo(money("1000"));
    }

    // "excluded shares"

    /**
     * Alex, 39 before 2026, holds half of Opco's votes and value; Kim, Alex's sibling, the other half (a related
     * business, "related business" (c)). Alex works no hours in it. Opco's taxation years end March 31, none of its
     * business income from services; in the year ended March 31, 2025 most of its income was derived from a related
     * business other than its own, in the year ended March 31, 2026 all of it from its own. "excluded shares" (a)(i)
     * reads "the last taxation year of the corporation that ends at or before that time", and (c) "the relevant
     * taxation year in subparagraph (a)(i)". February 1: the year ended March 31, 2025; (c) fails, so no excluded
     * shares; (e)(i) and (e)(ii) fail: $10,000 of split income. June 1: the year ended March 31, 2026; (a)(i), (b) (half
     * the votes and value) and (c) hold, not a professional corporation: excluded, as excluded shares ((g)(i)). Split
     * income $10,000.
     */
    @Test
    void theExcludedSharesIncomeTestIsTheLastTaxationYearEnded() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1986-03-01", KIM)
                        .holdings(List.of(holding("opco", "0.5").build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .taxationYears(List.of(taxationYear("2025-03-31", false), taxationYear("2026-03-31", true)))
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(KIM, "0.5")))
                        .build()))
                .dividends(List.of(
                        dividend("opco", "10000").receivedOn(day("2026-02-01")).build(),
                        dividend("opco", "10000").receivedOn(day("2026-06-01")).build()))
                .build());

        assertDividends(response).containsExactly(answer(false, "0", null), answer(true, "10000", EXCLUDED_SHARES));
        assertThat(response.splitIncome()).isEqualTo(money("10000"));
    }

    /**
     * Alex, 39 before 2026, holds 10 of Opco's 100 voting A shares and 90 of its 900 non-voting B shares, every share
     * worth $0; Kim, Alex's sibling, holds the rest and works in Opco's business, so it's a related business of Alex's
     * ("related business" (a)(ii)). Opco isn't a professional corporation, earns less than 90% of its business income
     * from services and all its income from its own business ("excluded shares" (a), (c)). Alex works no hours in it.
     * "excluded shares" (b): 10 of 100 votes is 10%, and a fair market value of $0 is "10% or more" of all the shares'
     * $0, a threshold, not a quotient: met. (e)(i) and (e)(ii) fail; (g)(i) holds, Alex 24 or older before the year: the
     * $10,000 dividend is excluded as excluded shares, split income nil.
     */
    @Test
    void sharesWorthNothingAreTenPercentOfNothing() {
        var a = ShareClassId.of("a");
        var b = ShareClassId.of("b");
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1986-03-01", KIM)
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(CorporationId.of("opco"))
                                .averageWeeklyHours(BigDecimal.ZERO)
                                .shareholdings(Shareholdings.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .shareClasses(List.of(shareClass(a, true, 100), shareClass(b, false, 900)))
                                        .shareholders(List.of(
                                                shares(ALEX, a, 10),
                                                shares(ALEX, b, 90),
                                                shares(KIM, a, 90),
                                                shares(KIM, b, 810)))
                                        .build())
                                .build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .shareholders(List.of(owner(ALEX, "0.1"), owner(KIM, "0.9")))
                        .activelyEngaged(List.of(KIM))
                        .build()))
                .dividends(List.of(dividend("opco", "10000").build()))
                .build());

        assertDividends(response).containsExactly(answer(true, "10000", EXCLUDED_SHARES));
        assertThat(response.splitIncome()).isEqualTo(money("0"));
    }

    // (1.1)(b): property acquired as a consequence of a death

    /**
     * Alex, 30 before 2026, holds Opco shares of his own and shares inherited from his parent Jamie, who died on June
     * 30, 2024 after five years of 20 hours a week or more in Opco's business. Kim, Alex's sibling, holds 70% of Opco (a
     * related business, "related business" (c)); Alex works no hours in it; Opco's income is from services, so no
     * excluded shares ("excluded shares" (a)(i)). Opco pays $6,000 on the inherited shares and $6,000 on his own.
     * Without (1.1)(b), the $6,000 on the inherited shares is split income (related, not engaged, no excluded shares,
     * past 24 so not (a), no return), so (b) applies. (b)(ii): Jamie engaged throughout five previous taxation years,
     * Alex is deemed so, and Opco's business is an excluded business of his ("excluded business" (b)), with no "in
     * respect of that property": for every amount derived from it. Both dividends excluded ((e)(ii)), split income nil.
     */
    @Test
    void sharesInheritedFromOneEngagedFiveYearsMakeTheBusinessExcluded() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1995-03-01", KIM)
                        .holdings(List.of(holding("opco", "0.3").build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .shareholders(List.of(owner(ALEX, "0.3"), owner(KIM, "0.7")))
                        .build()))
                .dividends(List.of(
                        dividend("opco", "6000")
                                .inheritedFrom(deceased(JAMIE, "1960-03-01", "2024-06-30")
                                        .holdings(List.of(holding("opco", "0")
                                                .priorYearsActivelyEngaged(5)
                                                .build()))
                                        .build())
                                .inheritedFromParent(true)
                                .build(),
                        dividend("opco", "6000").build()))
                .build());

        assertDividends(response)
                .containsExactly(answer(true, "6000", EXCLUDED_BUSINESS), answer(true, "6000", EXCLUDED_BUSINESS));
        assertThat(response.splitIncome()).isEqualTo(money("0"));
    }

    /**
     * Alex, 30 before 2026, inherited Opco shares from his parent Jamie, who died on December 31, 2025, having worked 20
     * hours a week or more in Opco's business in four years before 2025 and 25 hours a week through 2025. Kim, Alex's
     * sibling, holds 70% (a related business, "related business" (c)); Alex works no hours in it; Opco's income is from
     * services. Opco pays $6,000 on the inherited shares in 2026. Without (1.1)(b) it is split income, so (b) applies.
     * (b)(ii)'s "throughout five previous taxation years", previous to 2026 and not necessarily consecutive, takes
     * Jamie's last taxation year, 2025 (s. 249(1)(c)): 25 hours a week, at least (1.1)(a)'s 20. Four and 2025 make five:
     * Opco's business is an excluded business of Alex's, the dividend excluded ((e)(ii)), split income nil.
     */
    @Test
    void theYearOfTheDeathIsOneOfTheFive() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1995-03-01", KIM)
                        .holdings(List.of(holding("opco", "0.3").build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .shareholders(List.of(owner(ALEX, "0.3"), owner(KIM, "0.7")))
                        .build()))
                .dividends(List.of(dividend("opco", "6000")
                        .inheritedFrom(deceased(JAMIE, "1960-03-01", "2025-12-31")
                                .holdings(List.of(holding("opco", "0")
                                        .averageWeeklyHours(new BigDecimal("25"))
                                        .priorYearsActivelyEngaged(4)
                                        .build()))
                                .build())
                        .inheritedFromParent(true)
                        .build()))
                .build());

        assertDividends(response).containsExactly(answer(true, "6000", EXCLUDED_BUSINESS));
        assertThat(response.splitIncome()).isEqualTo(money("0"));
    }

    /**
     * 2027. Alex, born June 1, 2005 (21 before the year), holds half of Opco's votes and value on shares inherited from
     * his aunt Kim (born April 1, 1990, died August 15, 2025); his mother Sam, a source individual, the other half, so
     * Opco's business is related ("related business" (c)). Opco isn't a professional corporation and earns less than 90%
     * of its business income from services. Alex works no hours in it, isn't a full-time student or eligible for the
     * disability tax credit; his reasonable return on arm's length capital ((f)(ii)) is $10,000, no contributions. Opco
     * pays $4,000 on the inherited shares. Without (1.1)(b): Alex 17 but not 24 before the year; not (a) (Kim isn't a
     * parent, no student or disability), (e)(i), (e)(ii) or (g); (f)(ii) excludes all $4,000. Nothing would be split
     * income in respect of the inherited shares, so (b) doesn't apply, and (b)(iii)'s deemed age of 24 doesn't reach (g)
     * for them. Excluded, $4,000, as a reasonable return on arm's length capital, not as on excluded shares; split income
     * nil.
     */
    @Test
    void theDeathRuleAppliesOnlyWhereTheAmountWouldBeSplitIncome() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2027))
                .individual(person(ALEX, "2005-06-01", SAM)
                        .holdings(List.of(holding("opco", "0.5")
                                .reasonableReturnOnArmsLengthCapital(money("10000"))
                                .build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(SAM, "0.5")))
                        .build()))
                .dividends(List.of(dividend("opco", "4000")
                        .inheritedFrom(deceased(KIM, "1990-04-01", "2025-08-15")
                                .holdings(List.of(holding("opco", "0.5").build()))
                                .build())
                        .build()))
                .build());

        assertDividends(response).containsExactly(answer(true, "4000", REASONABLE_RETURN_ON_ARMS_LENGTH_CAPITAL));
        assertThat(response.splitIncome()).isEqualTo(money("0"));
    }

    /**
     * 2033. Alex, 40 before the year, holds Holdco shares of his own and shares inherited from his parent Jamie, who
     * died on September 30, 2030 after six previous years of 20 hours a week or more in Holdco's business. Kim, Alex's
     * sibling, holds half (a related business, "related business" (c)); Holdco is a professional corporation, so no
     * excluded shares ("excluded shares" (a)(ii)). Alex works no hours in it; his reasonable return ((g)(ii)) is $9,000.
     * Holdco pays $5,000 on the inherited shares (given first) and $8,000 on his own. Without (1.1)(b): past 24, so not
     * (a); not (e)(i), (e)(ii) or (g)(i); (g)(ii) excludes up to $9,000 of the $13,000. The return set for the most
     * excluded (docs/model/tosi.md, Conventions) goes, testing (b)'s condition, to the dividends not on inherited
     * property first: $8,000 on his own, $1,000 on the inherited $5,000, so $4,000 in respect of the inherited shares
     * would be split income and (b) applies. (b)(ii): Jamie engaged throughout five previous years (six), so Holdco's
     * business is Alex's excluded business ("excluded business" (b)), for every amount from it. Both excluded wholly
     * ((e)(ii)), $5,000 and $8,000; split income nil; in the other order the same.
     */
    @Test
    void theReturnGoesToTheHeirsOwnDividendsFirstWhenTestingTheDeathRule() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2033))
                .individual(person(ALEX, "1992-05-01", KIM)
                        .holdings(List.of(holding("holdco", "0.5")
                                .reasonableReturn(money("9000"))
                                .build()))
                        .build())
                .corporations(List.of(corporation("holdco")
                        .servicesIncome(true)
                        .professionalCorporation(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(KIM, "0.5")))
                        .build()))
                .dividends(List.of(
                        dividend("holdco", "5000")
                                .inheritedFrom(deceased(JAMIE, "1962-02-01", "2030-09-30")
                                        .holdings(List.of(holding("holdco", "0.2")
                                                .priorYearsActivelyEngaged(6)
                                                .build()))
                                        .build())
                                .inheritedFromParent(true)
                                .build(),
                        dividend("holdco", "8000").build()))
                .build());

        assertDividends(response)
                .containsExactly(answer(true, "5000", EXCLUDED_BUSINESS), answer(true, "8000", EXCLUDED_BUSINESS));
        assertThat(response.splitIncome()).isEqualTo(money("0"));
    }

    // (1.1)(c): a spouse's amounts

    /**
     * Alex, 50 before 2026, holds half of Opco; Jamie, Alex's sibling, the other half (a related business, "related
     * business" (c)); Alex works no hours in it and Opco's income is from services, so none of Alex's own exclusions
     * applies. Sam, Alex's common-law partner, 65 before the year, with five earlier years of 20 hours a week in Opco's
     * business (an excluded business of Sam's), separates from Alex for good on February 15, 2026 because of a
     * breakdown. s. 248(1) "common-law partner": not deemed to cohabit if "living separate and apart at the particular
     * time for a period of at least 90 days that includes the particular time because of a breakdown", so Sam ceases to
     * be the partner on February 15; (1.1)(c)(i) asks for the partner when the amount is received. $10,000 on February
     * 1: excluded, as the spouse's ((e)(ii) for Sam). $10,000 on June 1: split income. Split income $10,000.
     */
    @Test
    void aCommonLawPartnerSeparatedByABreakdownIsOneNoLonger() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1975-03-01", JAMIE)
                        .holdings(List.of(holding("opco", "0.5").build()))
                        .build())
                .spouse(person(SAM, "1960-03-01", ALEX, JAMIE)
                        .holdings(List.of(holding("opco", "0")
                                .priorYearsActivelyEngaged(5)
                                .build()))
                        .unionEndDate(day("2026-02-15"))
                        .build())
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(JAMIE, "0.5")))
                        .build()))
                .dividends(List.of(
                        dividend("opco", "10000").receivedOn(day("2026-02-01")).build(),
                        dividend("opco", "10000").receivedOn(day("2026-06-01")).build()))
                .build());

        assertDividends(response).containsExactly(answer(true, "10000", SPOUSE_AGED_64), answer(false, "0", null));
        assertThat(response.splitIncome()).isEqualTo(money("10000"));
    }

    /**
     * Alex, 50 before 2026, holds half of Opco; Jamie, Alex's sibling, the other half (a related business); Alex works
     * no hours in it and Opco's income is from services, so none of Alex's own exclusions applies. Sam, Alex's spouse,
     * divorces Alex on April 30, 2026; Kim marries Alex on August 1. Both are 65 before the year with five earlier years
     * of 20 hours a week or more in Opco's business, an excluded business of each ("excluded business" (b)). (1.1)(c)(i)
     * names no time at which the other must be the spouse, and where the section means a time in the year it says so,
     * so it's the time the amount is received. $10,000 on each of February 1 (Sam the spouse, separated or not, until
     * the divorce: excluded, as the spouse's), June 1 (no spouse: split income) and September 1 (Kim: excluded, as the
     * spouse's). Split income $10,000.
     */
    @Test
    void eachAmountIsTheSpousesAtTheTimeItIsReceived() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1975-03-01", JAMIE)
                        .holdings(List.of(holding("opco", "0.5").build()))
                        .build())
                .spouse(person(KIM, "1960-03-01", ALEX, JAMIE)
                        .holdings(List.of(holding("opco", "0")
                                .priorYearsActivelyEngaged(5)
                                .build()))
                        .unionStartDate(day("2026-08-01"))
                        .build())
                .otherSpouses(List.of(person(SAM, "1960-03-01", ALEX, JAMIE)
                        .holdings(List.of(holding("opco", "0")
                                .priorYearsActivelyEngaged(5)
                                .build()))
                        .unionEndDate(day("2026-04-30"))
                        .build()))
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(JAMIE, "0.5")))
                        .build()))
                .dividends(List.of(
                        dividend("opco", "10000").receivedOn(day("2026-02-01")).build(),
                        dividend("opco", "10000").receivedOn(day("2026-06-01")).build(),
                        dividend("opco", "10000").receivedOn(day("2026-09-01")).build()))
                .build());

        assertDividends(response)
                .containsExactly(
                        answer(true, "10000", SPOUSE_AGED_64),
                        answer(false, "0", null),
                        answer(true, "10000", SPOUSE_AGED_64));
        assertThat(response.splitIncome()).isEqualTo(money("10000"));
    }

    /**
     * Alex, 39 before 2026, receives $5,000 from Opco, whose shares Alex and Kim, Alex's sibling, hold half each. Sam,
     * Alex's spouse, born March 1, 1970, dies on May 1, 2026, having worked 30 hours a week in Opco's business until the
     * death (about 10 averaged over the year it operates) and 20 or more in five earlier years. Alex works no hours in
     * it; Opco's income is from services. Alex's own exclusions fail (a related business, not engaged, no excluded
     * shares); (1.1)(c)(i) doesn't apply (Sam, 55, not 64 before the year). (1.1)(c)(ii): Sam was the spouse
     * "immediately before their death", and the amount is judged in Sam's income for the last taxation year, 2026 (s.
     * 249(1)(c)): a related business of Sam's (Kim related to Sam by marriage) and an excluded business, by "any five
     * prior taxation years" ("excluded business" (b)) though 2026's average is short of 20. So excluded for Sam
     * ((e)(ii)), deemed so for Alex, before the death or after: excluded as the deceased spouse's, split income nil.
     */
    @Test
    void aSpouseDyingInTheYearIsAskedOnTheirLastYear() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1986-03-01", SAM, KIM)
                        .holdings(List.of(holding("opco", "0.5").build()))
                        .build())
                .spouse(deceased(SAM, "1970-03-01", "2026-05-01")
                        .sourceIndividuals(List.of(ALEX, KIM))
                        .holdings(List.of(holding("opco", "0")
                                .averageWeeklyHours(new BigDecimal("10"))
                                .priorYearsActivelyEngaged(5)
                                .build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(KIM, "0.5")))
                        .build()))
                .dividends(List.of(dividend("opco", "5000").build()))
                .build());

        assertDividends(response).containsExactly(answer(true, "5000", DECEASED_SPOUSE));
        assertThat(response.splitIncome()).isEqualTo(money("0"));
    }

    /**
     * Alex, 45 before 2026, holds half of Opco; Kim, Alex's sibling, the other half. Sam, Alex's spouse, born March 1,
     * 1955, dies on June 30, 2026, working no hours in Opco's business and holding none of its shares; Sam's reasonable
     * return on Opco ((g)(ii)) is $6,000. Opco's income is from services. $5,000 to Alex on March 1, before the death,
     * and $5,000 on September 1, after it. Alex's own exclusions fail (related, not engaged, services, no return). For
     * Sam the business is related too and no excluded business; what excludes an amount for Sam is the one $6,000
     * return. (1.1)(c)(i): Sam is 64 before the year and the spouse on March 1, not September 1 (the union ends with the
     * death), the amount judged in Sam's 2026 income. (1.1)(c)(ii): the spouse immediately before the death, the amount
     * judged in Sam's last taxation year, also 2026 (s. 249(1)(c)): both amounts. Both paragraphs put the amounts in the
     * same person's income for the same year, with one $6,000 return: "or" lets either reach an amount, not each add a
     * return. March first, wholly: $5,000, as the spouse's of 64; then $1,000 of September's as the deceased spouse's,
     * not wholly; split income $4,000.
     */
    @Test
    void aSpouseOf64DyingInTheYearHasOneReturnForBothParagraphs() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1980-03-01", SAM, KIM)
                        .holdings(List.of(holding("opco", "0.5").build()))
                        .build())
                .spouse(deceased(SAM, "1955-03-01", "2026-06-30")
                        .sourceIndividuals(List.of(ALEX, KIM))
                        .holdings(List.of(holding("opco", "0")
                                .reasonableReturn(money("6000"))
                                .build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(KIM, "0.5")))
                        .build()))
                .dividends(List.of(
                        dividend("opco", "5000").receivedOn(day("2026-03-01")).build(),
                        dividend("opco", "5000").receivedOn(day("2026-09-01")).build()))
                .build());

        assertDividends(response)
                .containsExactly(answer(true, "5000", SPOUSE_AGED_64), answer(false, "1000", DECEASED_SPOUSE));
        assertThat(response.splitIncome()).isEqualTo(money("4000"));
    }

    /**
     * Alex, 40 before 2026, and Sam, 70, each hold half of Opco, a professional corporation; neither works in it. They
     * divorce on June 30, 2026. Opco pays Alex $1,000 on March 1 (O1) and $1,000 on September 1 (O2). Alex's reasonable
     * return ((g)(ii)) is $1,000 for the year; so is Sam's, on Sam's own facts. For Alex each dividend is from a related
     * business (Sam's half, "related business" (c)), not engaged, no excluded shares; (g)(ii) excludes up to $1,000 of
     * either. (1.1)(c)(i): Sam, 64 before the year, is the spouse when O1 is received, not O2; on Sam's facts O1 is from
     * a related business and Sam's $1,000 return makes up to $1,000 of it excluded for Sam, so for Alex. Set for the
     * most excluded (docs/model/tosi.md, Conventions): Sam's on O1, Alex's on O2, both wholly excluded, $1,000 each, O1
     * as the spouse's of 64, O2 as a reasonable return; split income nil. Set in the request's order instead (Alex's on
     * O1), O2 would be $1,000 of split income.
     */
    @Test
    void theReturnsAreSetForTheMostExcluded() {
        var response = calculate(TosiRequest.builder()
                .year(Year.of(2026))
                .individual(person(ALEX, "1985-02-01", SAM)
                        .holdings(List.of(holding("opco", "0.5")
                                .reasonableReturn(money("1000"))
                                .build()))
                        .build())
                .spouse(person(SAM, "1955-02-01", ALEX)
                        .unionEndDate(day("2026-06-30"))
                        .holdings(List.of(holding("opco", "0.5")
                                .reasonableReturn(money("1000"))
                                .build()))
                        .build())
                .corporations(List.of(corporation("opco")
                        .servicesIncome(true)
                        .professionalCorporation(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(SAM, "0.5")))
                        .build()))
                .dividends(List.of(
                        dividend("opco", "1000").receivedOn(day("2026-03-01")).build(),
                        dividend("opco", "1000").receivedOn(day("2026-09-01")).build()))
                .build());

        assertDividends(response)
                .containsExactly(answer(true, "1000", SPOUSE_AGED_64), answer(true, "1000", REASONABLE_RETURN));
        assertThat(response.splitIncome()).isEqualTo(money("0"));
    }

    /**
     * The request normalized (completed and validated) and calculated, as the endpoint does, then with its dividends in
     * every other order: the returns are set for the most excluded, each dividend in the order received taking the most
     * it can exclude of it, so every order gives each dividend, and the split income, the same answer.
     */
    private TosiResponse calculate(TosiRequest request) {
        var normalized = TosiTestUtils.NORMALIZER.normalize(request);
        var answered = TosiTestUtils.CALCULATOR.calculate(normalized);
        var dividends = normalized.getDividends();
        for (var order : orders(dividends.size())) {
            var permuted = TosiTestUtils.CALCULATOR.calculate(
                    normalized.withDividends(order.stream().map(dividends::get).toList()));
            assertThat(permuted.splitIncome()).as("in the order %s", order).isEqualTo(answered.splitIncome());
            for (int k = 0; k < order.size(); k++) {
                assertThat(permuted.dividends().get(k))
                        .as("in the order %s", order)
                        .isEqualTo(answered.dividends().get(order.get(k)));
            }
        }
        return answered;
    }

    /** Every order of n indices. */
    private static List<List<Integer>> orders(int n) {
        if (n == 0) {
            return List.of(List.of());
        }
        var orders = new ArrayList<List<Integer>>();
        for (var shorter : orders(n - 1)) {
            for (int at = 0; at <= shorter.size(); at++) {
                var order = new ArrayList<>(shorter);
                order.add(at, n - 1);
                orders.add(order);
            }
        }
        return orders;
    }

    /** Each dividend: wholly excluded, its excluded amount and its exclusion. */
    private ListAssert<Tuple> assertDividends(TosiResponse response) {
        return assertThat(response.dividends().stream()
                .map(d -> tuple(d.excluded(), d.excludedAmount(), d.exclusion()))
                .toList());
    }

    private Tuple answer(boolean excluded, String excludedAmount, @Nullable Exclusion exclusion) {
        return tuple(excluded, money(excludedAmount), exclusion);
    }

    /** A person resident in Canada, with these source individuals. */
    private static TosiRequest.Individual.IndividualBuilder person(PersonId id, String born, PersonId... sources) {
        return TosiRequest.Individual.builder().id(id).birthDate(day(born)).sourceIndividuals(List.of(sources));
    }

    private static TosiRequest.Individual.IndividualBuilder deceased(PersonId id, String born, String died) {
        return person(id, born).deathDate(day(died));
    }

    /** No hours in the corporation's business this year or any earlier, and this share of its votes and value. */
    private static TosiRequest.Holding.HoldingBuilder holding(String corporation, String share) {
        return TosiRequest.Holding.builder()
                .corporationId(CorporationId.of(corporation))
                .averageWeeklyHours(BigDecimal.ZERO)
                .votes(Rate.of(share))
                .value(Rate.of(share));
    }

    /** Carrying on its own business, all its income from it; a test names its services and its holders. */
    private static TosiRequest.Corporation.CorporationBuilder corporation(String id) {
        return TosiRequest.Corporation.builder()
                .id(CorporationId.of(id))
                .ownBusinessIncome(true)
                .carriesOnBusiness(true);
    }

    /** $100,000 of business income, none from services, all from its own business or not. */
    private static TosiRequest.TaxationYear taxationYear(String end, boolean ownBusinessIncome) {
        return TosiRequest.TaxationYear.builder()
                .end(day(end))
                .businessIncome(money("100000"))
                .fromServices(money("0"))
                .ownBusinessIncome(ownBusinessIncome)
                .build();
    }

    private static TosiRequest.Dividend.DividendBuilder dividend(String corporation, String taxableAmount) {
        return TosiRequest.Dividend.builder()
                .corporationId(CorporationId.of(corporation))
                .taxableAmount(money(taxableAmount));
    }

    /** A class of shares each worth $0. */
    private static ShareClass shareClass(ShareClassId id, boolean voting, int issued) {
        return ShareClass.builder()
                .id(id)
                .voting(voting)
                .issuedShares(BigDecimal.valueOf(issued))
                .fairMarketValuePerShare(UnitPrice.ZERO)
                .build();
    }

    private static Shareholding shares(PersonId holder, ShareClassId shareClass, int shares) {
        return Shareholding.builder()
                .holderId(holder)
                .shareClassId(shareClass)
                .shares(BigDecimal.valueOf(shares))
                .build();
    }
}
