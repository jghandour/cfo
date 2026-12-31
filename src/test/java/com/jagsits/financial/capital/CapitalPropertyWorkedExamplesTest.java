package com.jagsits.financial.capital;

import static com.jagsits.financial.capital.CapitalPropertyTestUtils.account;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.beneficiaries;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.buy;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.calculate;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.corporation;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.dividend;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.held;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.holding;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.passing;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.person;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.registered;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sale;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sell;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.spouses;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.then;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.trust;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.year;
import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.capital.CapitalPropertyRequest.ConnectedIndividuals;
import com.jagsits.financial.capital.CapitalPropertyRequest.DividendReceived.Kind;
import com.jagsits.financial.capital.CapitalPropertyRequest.TrustBeneficiaries;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The capital property calculator at whole cases worked by hand from the law before the engine ran, each with its
 * working: a loss on a share less the dividends received on it (ITA s. 112(3) to (3.32), (6.1)), a person's superficial
 * loss and the cost it adds (s. 54 "superficial loss", 40(2)(g)(i), 53(1)(f)) across deaths (s. 70(5), (6)) and trusts
 * (s. 251.1(1)(g), (h)), and a corporation's or a trust's suspended loss and its realization (s. 40(3.3), (3.4)). Each
 * asserts the figures its working gives, on the forms' lines.
 */
class CapitalPropertyWorkedExamplesTest implements WithAssertions {

    /** A trust whose one majority-interest beneficiary is given. */
    private static TrustBeneficiaries.TrustBeneficiariesBuilder trustFor(String trust, String beneficiary) {
        return beneficiaries(trust).majorityInterestBeneficiaryIds(List.of(PartyId.of(beneficiary)));
    }

    private static ConnectedIndividuals connected(String first, String second) {
        return ConnectedIndividuals.builder()
                .first(PersonId.of(first))
                .second(PersonId.of(second))
                .build();
    }

    /** Each disposition's owner, what s. 112(3) takes off, its superficial and suspended loss, and its gain or loss. */
    private ListAssert<Tuple> assertDispositions(CapitalPropertyResponse response) {
        return assertThat(response.dispositions().stream()
                .map(d -> tuple(
                        d.ownerId().value(),
                        d.lessDividendsReceived(),
                        d.superficialLoss(),
                        d.suspendedLoss(),
                        d.gainOrLoss()))
                .toList());
    }

    private Tuple disposition(String owner, String less, String superficial, String suspended, String gain) {
        return tuple(owner, money(less), money(superficial), money(suspended), money(gain));
    }

    /** Each cost addition's owner, account, day and amount (s. 53(1)(f)). */
    private ListAssert<Tuple> assertCostAdditions(CapitalPropertyResponse response) {
        return assertThat(response.costAdditions().stream()
                .map(a -> tuple(a.ownerId().value(), a.accountId().value(), a.date(), a.amount()))
                .toList());
    }

    private Tuple costAddition(String owner, String account, String date, String amount) {
        return tuple(owner, account, day(date), money(amount));
    }

    /** The one suspended loss's realizations, each its day and loss (s. 40(3.4)(b)). */
    private ListAssert<Tuple> assertRealizations(CapitalPropertyResponse response) {
        assertThat(response.suspendedLosses()).hasSize(1);
        return assertThat(response.suspendedLosses().getFirst().realizations().stream()
                .map(r -> tuple(r.date(), r.loss()))
                .toList());
    }

    private Tuple realization(String date, String loss) {
        return tuple(day(date), money(loss));
    }

    /** T1 Schedule 3: each person's year, lines 13199 and 13200. */
    private ListAssert<Tuple> assertSchedule3(CapitalPropertyResponse response) {
        return assertThat(response.schedule3().stream()
                .map(s -> tuple(s.personId().value(), s.year().getValue(), s.sharesProceeds(), s.sharesGainOrLoss()))
                .toList());
    }

    private Tuple schedule3(String person, int year, String proceeds, String gain) {
        return tuple(person, year, money(proceeds), money(gain));
    }

    /**
     * T2 Schedule 6: each taxation year's end, its suspended losses realized, line 160, the year's gains or losses at
     * the cent and line A.
     */
    private ListAssert<Tuple> assertSchedule6(CapitalPropertyResponse response) {
        return assertThat(response.schedule6().stream()
                .map(s -> tuple(
                        s.taxYearEnd(),
                        s.suspendedLossesRealized(),
                        s.section112Adjustment(),
                        s.capitalGainsOrLosses(),
                        s.sharesGainOrLoss()))
                .toList());
    }

    private Tuple schedule6(String taxYearEnd, String realized, String line160, String year, String lineA) {
        return tuple(day(taxYearEnd), money(realized), money(line160), money(year), money(lineA));
    }

    /** T3 Schedule 1: each trust's taxation year's end, its suspended losses realized, lines 1031 and 1032. */
    private ListAssert<Tuple> assertT3Schedule1(CapitalPropertyResponse response) {
        return assertThat(response.t3Schedule1().stream()
                .map(s -> tuple(
                        s.trustId().value(),
                        s.taxYearEnd(),
                        s.suspendedLossesRealized(),
                        s.sharesProceeds(),
                        s.sharesGainOrLoss()))
                .toList());
    }

    private Tuple t3Schedule1(String trust, String taxYearEnd, String realized, String proceeds, String gain) {
        return tuple(trust, day(taxYearEnd), money(realized), money(proceeds), money(gain));
    }

    // s. 112(3) to (3.32), (6.1): a loss on a share less the dividends received on it

    /**
     * s. 54 "superficial loss" is "the taxpayer's loss from the disposition", the loss as s. 112(3) deems it. Alex
     * sells 100 shares for $7,000 that cost $10,000, having received $1,000 of capital dividends on them, and buys 50
     * back on March 20, held on April 1. The $3,000 loss less $1,000 (s. 112(3)(a)) is $2,000; 50 of the 100 sold have
     * a substitute in the period January 31 to April 1, so $2,000 x 50 / 100 = $1,000 is nil (s. 40(2)(g)(i)) and added
     * to the 50 shares' cost from April 1 (s. 53(1)(f)); $1,000 is left.
     */
    @Test
    void aLossIsSuperficialAsTheDividendsReceivedLeaveIt() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex")))
                .accounts(List.of(account("alex-cash", "alex")))
                .holdings(List.of(holding("alex-cash", "2026-02-27", 100)))
                .trades(List.of(
                        sale("2026-03-02", "alex-cash", 100, "7000", "10000")
                                .dividendsReceived(
                                        List.of(dividend(Kind.CAPITAL, "1000").build()))
                                .build(),
                        buy("2026-03-20", "alex-cash", 50)))
                .build());

        assertDispositions(response).containsExactly(disposition("alex", "1000", "1000", "0", "-1000"));
        assertCostAdditions(response).containsExactly(costAddition("alex", "alex-cash", "2026-04-01", "1000"));
        assertSchedule3(response).containsExactly(schedule3("alex", 2026, "7000", "-1000"));
    }

    /**
     * A family trust sells three listed shareholdings on November 30, 2026, each at a loss, nothing bought back. Every
     * dividend is a qualified dividend (s. 112(6.1)(a): none under s. 84(3)).
     *
     * <p>The first, acquired January 10, 2026 (not owned throughout the 365 days, so neither (3.31) nor (3.32) leaves
     * anything out, nor does (3.2)(a)(ii)(C) count the $600), a $10,000 loss: taxable dividends of $600 designated to a
     * corporation, $400 to an individual and $200 kept; a $5,000 capital dividend kept. (a): the lesser of (i) $5,000
     * and (ii) $10,000 less (A) and (B), $9,400: $5,000; (b)(i): $600. $5,600 off, $4,400 left.
     *
     * <p>The second, acquired June 1, 2024, a $10,000 loss: $800 of taxable dividends designated to a corporation with
     * less than 5% of each class owned; a $9,500 capital dividend kept, its 5% not established. (3.32) leaves the $800
     * out of (b); (a): (i) $9,500, (ii) $10,000 less (C) $800 = $9,200: $9,200 off, $800 left.
     *
     * <p>The third, acquired because of s. 104(4), whose deemed disposition gave a $4,000 gain, a $6,000 loss, so
     * (3.3) applies in place of (3.2): a $3,000 capital dividend kept after that day, and a $500 life insurance capital
     * dividend designated to a corporation ((3.2)(b)(ii)'s, not (3.3)'s). (3.3)(a): the lesser of $3,000 and $6,000,
     * exceeding (iii) half the lesser of $6,000 and $4,000, $2,000, by $1,000; (b) none: $1,000 off, $5,000 left.
     *
     * <p>T3 Schedule 1's line 3: -$4,400 - $800 - $5,000 = -$10,200.
     */
    @Test
    void aTrustsLossesAreLessItsDividendsByWhoTheyWereDesignatedTo() {
        var response = calculate(CapitalPropertyRequest.builder()
                .trusts(List.of(trust("family")))
                .accounts(List.of(account("family-cash", "family")))
                .trades(List.of(
                        sale("2026-11-30", "family-cash", 1000, "20000", "30000")
                                .security("ACME")
                                .dividendsReceived(List.of(
                                        dividend(Kind.TAXABLE, "600")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .lessThanFivePercentOfEachClassOwned(true)
                                                .ownedSince(day("2026-01-10"))
                                                .build(),
                                        dividend(Kind.TAXABLE, "400")
                                                .ownedSince(day("2026-01-10"))
                                                .build(),
                                        dividend(Kind.TAXABLE, "200")
                                                .ownedSince(day("2026-01-10"))
                                                .build(),
                                        dividend(Kind.CAPITAL, "5000")
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .ownedSince(day("2026-01-10"))
                                                .build()))
                                .build(),
                        sale("2026-11-30", "family-cash", 1000, "40000", "50000")
                                .security("BETA")
                                .dividendsReceived(List.of(
                                        dividend(Kind.TAXABLE, "800")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .lessThanFivePercentOfEachClassOwned(true)
                                                .ownedSince(day("2024-06-01"))
                                                .build(),
                                        dividend(Kind.CAPITAL, "9500")
                                                .ownedSince(day("2024-06-01"))
                                                .build()))
                                .build(),
                        sale("2026-11-30", "family-cash", 1000, "10000", "16000")
                                .security("GAMMA")
                                .deemedDispositionGain(money("4000"))
                                .dividendsReceived(List.of(
                                        dividend(Kind.CAPITAL, "3000").build(),
                                        dividend(Kind.LIFE_INSURANCE_CAPITAL, "500")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .build()))
                                .build()))
                .build());

        assertDispositions(response)
                .containsExactly(
                        disposition("family", "5600", "0", "0", "-4400"),
                        disposition("family", "9200", "0", "0", "-800"),
                        disposition("family", "1000", "0", "0", "-5000"));
        assertT3Schedule1(response).containsExactly(t3Schedule1("family", "2026-12-31", "0", "70000", "-10200"));
    }

    // s. 54 "superficial loss", 40(2)(g)(i), 53(1)(f): a person's superficial loss

    /**
     * s. 53(1)(f) at the cent, by the largest remainder (docs/model/conventions.md, Splitting an amount at the cent).
     * Alex sells 3 units for $7 that cost $8; Sam, his spouse, buys one in each of her two cash accounts and one in her
     * TFSA, all held at the period's end: the whole $1.00 is superficial. Sam holds 2 of the 3 substituted units (her
     * identical properties one cost base across her accounts, s. 47(1)), the TFSA's trust 1: 66 2/3 and 33 1/3 cents,
     * floors $0.66 and $0.33, the cent left to Sam's larger remainder: $0.67 and $0.33. Hers is recorded on her
     * accounts by their units, 33 1/2 cents each, the cent left to the tie's first id: sam-cash $0.34, sam-trading
     * $0.33. A running total in the accounts' order would have given her $0.66 and the plan her cent.
     */
    @Test
    void theCostAddedIsSplitAmongTheHoldersBeforeTheirAccounts() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex"), person("sam")))
                .accounts(List.of(
                        account("alex-cash", "alex"),
                        account("sam-cash", "sam"),
                        registered("sam-tfsa", "sam"),
                        account("sam-trading", "sam")))
                .affiliations(List.of(
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .holdings(List.of(holding("alex-cash", "2026-02-27", 3)))
                .trades(List.of(
                        sell("2026-03-01", "alex-cash", 3, "7", "8"),
                        buy("2026-03-10", "sam-cash", 1),
                        buy("2026-03-12", "sam-tfsa", 1),
                        buy("2026-03-15", "sam-trading", 1)))
                .build());

        assertDispositions(response).containsExactly(disposition("alex", "0", "1", "0", "0"));
        assertCostAdditions(response)
                .containsExactly(
                        costAddition("sam", "sam-cash", "2026-03-31", "0.34"),
                        costAddition("sam", "sam-trading", "2026-03-31", "0.33"));
        assertSchedule3(response).containsExactly(schedule3("alex", 2026, "7", "0"));
    }

    /**
     * Alex sells 100 units for $700 that cost $1,000 on November 20, 2026 and buys 40 back on November 22; his spouse
     * Sam buys 100 on November 25 and keeps them. Alex dies on December 1, his 40 units deemed disposed of immediately
     * before at $300 against a cost of $280 (s. 70(5)(a)). The loss's period runs from October 21 to December 20: at
     * its end Alex owns nothing, and no one is affiliated with him, a marriage ending with the death (s. 251.1(1)(a)),
     * so the loss isn't superficial (s. 54 (b)) though identical property was acquired in the period ((a)): it stands,
     * $300, and nothing is added to Sam's cost. The death's disposition, a $20 gain, is never superficial (s. 54 (c)).
     * His final return's Schedule 3: proceeds $700 + $300, -$300 + $20 = -$280.
     */
    @Test
    void aSellerDeadByThePeriodsEndKeepsTheLossWhateverTheSurvivingSpouseHolds() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-12-01"), person("sam")))
                .accounts(List.of(account("alex-cash", "alex"), account("sam-cash", "sam")))
                .affiliations(List.of(
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .holdings(List.of(holding("alex-cash", "2026-11-18", 100)))
                .trades(List.of(
                        sell("2026-11-20", "alex-cash", 100, "700", "1000"),
                        buy("2026-11-22", "alex-cash", 40),
                        buy("2026-11-25", "sam-cash", 100),
                        sale("2026-12-01", "alex-cash", 40, "300", "280")
                                .atDeath(true)
                                .build()))
                .build());

        assertDispositions(response)
                .containsExactly(disposition("alex", "0", "0", "0", "-300"), disposition("alex", "0", "0", "0", "20"));
        assertThat(response.costAdditions()).isEmpty();
        assertSchedule3(response).containsExactly(schedule3("alex", 2026, "1000", "-280"));
    }

    /**
     * Kit sells 100 units for $700 that cost $1,000 on December 1, 2026. Her parent Alex, affiliated with no one,
     * holds 60 units and dies on December 31, leaving the account to Kit: deemed disposed of immediately before the
     * death at $420 against his $360 (s. 70(5)(a)), acquired by Kit at the death at that value ((5)(b)). Kit's loss's
     * period runs from November 1 to December 31: she acquires 60 identical units in it, at the death (s. 54 (a)), and
     * owns them at its end ((b)): $300 x 60 / 100 = $180 is nil and added to those units' cost (s. 53(1)(f)), $120
     * left. Alex's $60 gain is deemed by s. 70, never superficial (s. 54 (c)).
     */
    @Test
    void unitsInheritedInThePeriodAreTheHeirsSubstitute() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-12-31"), person("kit")))
                .accounts(List.of(passing("alex-cash", "alex", "kit"), account("kit-cash", "kit")))
                .affiliations(List.of(year(2026).build()))
                .holdings(List.of(holding("alex-cash", "2026-11-02", 60), holding("kit-cash", "2026-11-02", 100)))
                .trades(List.of(
                        sell("2026-12-01", "kit-cash", 100, "700", "1000"),
                        sale("2026-12-31", "alex-cash", 60, "420", "360")
                                .atDeath(true)
                                .build()))
                .build());

        assertDispositions(response)
                .containsExactly(disposition("kit", "0", "180", "0", "-120"), disposition("alex", "0", "0", "0", "60"));
        assertCostAdditions(response).containsExactly(costAddition("kit", "alex-cash", "2026-12-31", "180"));
        assertSchedule3(response)
                .containsExactly(schedule3("kit", 2026, "700", "-120"), schedule3("alex", 2026, "420", "60"));
    }

    /**
     * Alex, Kit and Jo, affiliated with no one. Alex holds 60 units and dies on December 31, 2026, leaving the account
     * to Kit; Kit dies on December 31, 2027, leaving it (the same 60 units) to Jo.
     *
     * <p>Alex's death: $420 against his $360, a $60 gain (s. 70(5)(a)); Kit acquires at $420 ((5)(b)). Kit sells her
     * own 100 units on January 15, 2027 for $700 that cost $1,000: its period runs from December 16, 2026 to February
     * 14, 2027, she acquired 60 identical units in it at Alex's death and owns them at its end: $180 superficial, added
     * to their cost, $420 + $180 = $600; $120 left. Jo sells her own 50 units on December 10, 2027 for $250 that cost
     * $500: its period runs from November 10, 2027 to January 9, 2028; she acquires the 60 units at Kit's death and
     * owns them at its end: the least of 50 sold, 60 acquired and 60 held is 50, so the whole $250 is superficial and
     * added to their cost. Kit's death: $480 against her $600, a $120 loss, never superficial (s. 54 (c)).
     *
     * <p>Schedule 3: Alex 2026, $420 and $60; Kit 2027, $700 + $480 and -$120 - $120; Jo 2027, $250 and nil.
     */
    @Test
    void anAccountPassedOnTwiceIsEachTakersSubstituteInTurn() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-12-31"), person("kit", "2027-12-31"), person("jo")))
                .accounts(List.of(
                        passing("alex-cash", "alex", "kit", then("kit", "jo")),
                        account("kit-cash", "kit"),
                        account("jo-cash", "jo")))
                .affiliations(List.of(year(2026).build(), year(2027).build()))
                .holdings(List.of(
                        holding("alex-cash", "2026-11-02", 60),
                        holding("kit-cash", "2026-11-02", 100),
                        holding("jo-cash", "2026-11-02", 50)))
                .trades(List.of(
                        sale("2026-12-31", "alex-cash", 60, "420", "360")
                                .atDeath(true)
                                .build(),
                        sell("2027-01-15", "kit-cash", 100, "700", "1000"),
                        sell("2027-12-10", "jo-cash", 50, "250", "500"),
                        sale("2027-12-31", "alex-cash", 60, "480", "600")
                                .atDeath(true)
                                .build()))
                .build());

        assertDispositions(response)
                .containsExactly(
                        disposition("alex", "0", "0", "0", "60"),
                        disposition("kit", "0", "180", "0", "-120"),
                        disposition("jo", "0", "250", "0", "0"),
                        disposition("kit", "0", "0", "0", "-120"));
        assertCostAdditions(response)
                .containsExactly(
                        costAddition("kit", "alex-cash", "2027-02-14", "180"),
                        costAddition("jo", "alex-cash", "2028-01-09", "250"));
        assertSchedule3(response)
                .containsExactly(
                        schedule3("alex", 2026, "420", "60"),
                        schedule3("kit", 2027, "1180", "-240"),
                        schedule3("jo", 2027, "250", "0"));
    }

    /**
     * On a day an account passes at two deaths, its deemed dispositions are in the order of those deaths, which the
     * account's chain gives, not the people's order (Kit is listed before Alex). Alex holds 100 units and dies on June
     * 30, 2027, leaving the account to Kit, who dies hours later, leaving it to Jo. Alex's death: $5,000 against his
     * $4,000, a $1,000 gain, his (s. 70(5)(a)); Kit acquires at $5,000 ((5)(b)). Kit's: $4,900 against her $5,000, a
     * $100 loss, hers, never superficial (s. 54 (c)); Jo acquires at the death. Jo sold her own 50 units on June 20 for
     * $2,250 that cost $2,500: in its period, May 21 to July 20, she acquired 100 identical units at Kit's death and
     * owns them at its end: the least of 50, 100 and 100 is 50, so the whole $250 is superficial and added to their
     * cost.
     */
    @Test
    void twoDeathsOnADayDeemTheirDispositionsInTheChainsOrder() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("jo"), person("kit", "2027-06-30"), person("alex", "2027-06-30")))
                .accounts(List.of(passing("alex-cash", "alex", "kit", then("kit", "jo")), account("jo-cash", "jo")))
                .affiliations(List.of(year(2027).build()))
                .holdings(List.of(holding("alex-cash", "2027-01-04", 100), holding("jo-cash", "2027-01-04", 50)))
                .trades(List.of(
                        sell("2027-06-20", "jo-cash", 50, "2250", "2500"),
                        sale("2027-06-30", "alex-cash", 100, "5000", "4000")
                                .atDeath(true)
                                .build(),
                        sale("2027-06-30", "alex-cash", 100, "4900", "5000")
                                .atDeath(true)
                                .build()))
                .build());

        assertDispositions(response)
                .containsExactly(
                        disposition("jo", "0", "250", "0", "0"),
                        disposition("alex", "0", "0", "0", "1000"),
                        disposition("kit", "0", "0", "0", "-100"));
        assertCostAdditions(response).containsExactly(costAddition("jo", "alex-cash", "2027-07-20", "250"));
        assertSchedule3(response)
                .containsExactly(
                        schedule3("jo", 2027, "2250", "0"),
                        schedule3("alex", 2027, "5000", "1000"),
                        schedule3("kit", 2027, "4900", "-100"));
    }

    // s. 40(3.3), (3.4): a corporation's or a trust's suspended loss

    /**
     * Alex's alter ego trust sells its 10 units for $60 that cost $100 on April 10, 2026. Sam's family trust buys 6 on
     * April 20 and sells them on June 1 at their cost; Kit's buys 4 on April 25 and keeps them. Each trust's
     * contributor is its majority-interest beneficiary; Alex and Sam are spouses, Kit their child, connected to each
     * by blood (s. 251(6)(a)).
     *
     * <p>Affiliated with the alter ego trust (s. 251.1(1)): Sam's trust by (h)(i), a contributor to each affiliated
     * (Alex and Sam, (a)) and a majority-interest beneficiary of each affiliated. Not Kit's: the contributors are
     * deemed affiliated as connected by blood ((4)(d)(iv)), but no majority-interest beneficiary of one is affiliated
     * with one of the other and no group is given. So 6 of the 10 units sold have a substitute in the period March 11
     * to May 10: $40 x 6 / 10 = $24 suspended (s. 40(3.4)(a)), a $16 loss on the day. After Sam's trust's sale on June
     * 1 no affiliated person owns the substituted property or identical property acquired in the 31 days before, so
     * the $24 is the alter ego trust's loss on June 1 ((b)(i)).
     *
     * <p>T3 Schedule 1: the alter ego trust's $60 of proceeds and -$16 - $24 = -$40, $24 of it realized; Sam's trust's
     * $36 and nil.
     */
    @Test
    void twoTrustsAreAffiliatedOnlyWhereTheirBeneficiariesAreAsWellAsTheirContributors() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex"), person("sam"), person("kit")))
                .trusts(List.of(trust("alex-alter-ego"), trust("sam-family"), trust("kit-family")))
                .accounts(List.of(
                        account("alex-alter-ego-cash", "alex-alter-ego"),
                        account("sam-family-cash", "sam-family"),
                        account("kit-family-cash", "kit-family")))
                .affiliations(List.of(year(2026)
                        .spouses(List.of(spouses("alex", "sam")))
                        .trusts(List.of(
                                trustFor("alex-alter-ego", "alex")
                                        .contributorIds(List.of(PartyId.of("alex")))
                                        .build(),
                                trustFor("sam-family", "sam")
                                        .contributorIds(List.of(PartyId.of("sam")))
                                        .build(),
                                trustFor("kit-family", "kit")
                                        .contributorIds(List.of(PartyId.of("kit")))
                                        .build()))
                        .connectedIndividuals(List.of(connected("alex", "kit"), connected("sam", "kit")))
                        .build()))
                .holdings(List.of(holding("alex-alter-ego-cash", "2026-03-31", 10)))
                .trades(List.of(
                        sell("2026-04-10", "alex-alter-ego-cash", 10, "60", "100"),
                        buy("2026-04-20", "sam-family-cash", 6),
                        buy("2026-04-25", "kit-family-cash", 4),
                        sell("2026-06-01", "sam-family-cash", 6, "36", "36")))
                .build());

        assertDispositions(response)
                .containsExactly(
                        disposition("alex-alter-ego", "0", "0", "24", "-16"),
                        disposition("sam-family", "0", "0", "0", "0"));
        assertRealizations(response).containsExactly(realization("2026-06-01", "24"));
        assertThat(response.schedule3()).isEmpty();
        assertT3Schedule1(response)
                .containsExactly(
                        t3Schedule1("alex-alter-ego", "2026-12-31", "24", "60", "-40"),
                        t3Schedule1("sam-family", "2026-12-31", "0", "36", "0"));
    }

    /**
     * A suspended loss is on the taxation year it is realized in. HoldCo, its taxation year ending June 30, sells 100
     * units for $500 that cost $1,000 on March 1, 2026; Alex, who controls it (s. 251.1(1)(b)(i)), buys 100 on March
     * 10 and owns them at the period's end, so the $500 loss is nil (s. 40(3.3), (3.4)(a)). He sells 40 on September 1
     * and the other 60 on October 15, gains of $52 and $88: realized unit by unit ((b)(i)), 40 units' $200 is HoldCo's
     * loss on September 1 and the other $300 on October 15. HoldCo also sells at a $300 gain on June 30, 2026, the
     * year's last day, and at a $200 gain on July 1.
     *
     * <p>March 1 is in the year ending June 30, 2026 (s. 249(1)(a), its year 2026 by s. 249(1.1)): Schedule 6, nil +
     * $300. The realizations are in the year ending June 30, 2027: $200 - $200 - $300 = -$300, $500 realized. By
     * calendar year it would have been one row of 2026, net nil. Alex's Schedule 3: $660 of proceeds, $140 gained.
     */
    @Test
    void aSuspendedLossIsOnTheTaxationYearItIsRealizedIn() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex")))
                .corporations(List.of(CapitalPropertyRequest.Corporation.builder()
                        .id(CorporationId.of("holdco"))
                        .taxYearEnd(MonthDay.parse("--06-30"))
                        .build()))
                .accounts(List.of(account("holdco-cash", "holdco"), account("alex-cash", "alex")))
                .affiliations(List.of(year(2026)
                        .corporations(List.of(held("holdco", Map.of("alex", 100))))
                        .build()))
                .holdings(List.of(holding("holdco-cash", "2026-02-27", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-cash", 100, "500", "1000"),
                        buy("2026-03-10", "alex-cash", 100),
                        sale("2026-06-30", "holdco-cash", 10, "800", "500")
                                .security("ABC")
                                .build(),
                        sale("2026-07-01", "holdco-cash", 10, "700", "500")
                                .security("DEF")
                                .build(),
                        sell("2026-09-01", "alex-cash", 40, "260", "208"),
                        sell("2026-10-15", "alex-cash", 60, "400", "312")))
                .build());

        assertRealizations(response)
                .containsExactly(realization("2026-09-01", "200"), realization("2026-10-15", "300"));
        assertSchedule6(response)
                .containsExactly(
                        schedule6("2026-06-30", "0", "0", "300", "300"),
                        schedule6("2027-06-30", "500", "0", "-300", "-300"));
        assertThat(response.schedule6()).extracting(s -> s.year().getValue()).containsExactly(2026, 2027);
        assertSchedule3(response).containsExactly(schedule3("alex", 2026, "660", "140"));
    }

    /**
     * s. 40(3.4)(b)(i) at the cent. HoldCo, which Alex controls, sells 4 units for $3.98 that cost $4; Alex buys 4 on
     * March 10 and sells one at a time on June 1, July 2, August 3 and September 3, each at its cost. The $0.02 is
     * suspended, half a cent a unit. What stays suspended after each sale is the units still owned's share of the
     * loss, at the cent (half up), and what's realized the rest: after June 1, 3 units, $0.015, $0.02, nothing
     * realized; after July 2, 2 units, $0.01, so $0.01 realized; after August 3, 1 unit, $0.005, $0.01, nothing; after
     * September 3 the last $0.01. Each part rounded on its own would have realized $0.01 three times and left -$0.01.
     * Schedule 6's line A is in dollars, nil; the year's loss at the cent, $0.02.
     */
    @Test
    void theUnitsStillOwnedKeepTheirShareSuspendedAtTheCent() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex")))
                .corporations(List.of(corporation("holdco")))
                .accounts(List.of(account("holdco-cash", "holdco"), account("alex-cash", "alex")))
                .affiliations(List.of(year(2026)
                        .corporations(List.of(held("holdco", Map.of("alex", 100))))
                        .build()))
                .holdings(List.of(holding("holdco-cash", "2026-02-27", 4)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-cash", 4, "3.98", "4"),
                        buy("2026-03-10", "alex-cash", 4),
                        sell("2026-06-01", "alex-cash", 1, "1", "1"),
                        sell("2026-07-02", "alex-cash", 1, "1", "1"),
                        sell("2026-08-03", "alex-cash", 1, "1", "1"),
                        sell("2026-09-03", "alex-cash", 1, "1", "1")))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(money("0.02"));
        assertRealizations(response)
                .containsExactly(realization("2026-07-02", "0.01"), realization("2026-09-03", "0.01"));
        assertSchedule3(response).containsExactly(schedule3("alex", 2026, "4", "0"));
        assertSchedule6(response).containsExactly(schedule6("2026-12-31", "0.02", "0", "-0.02", "0"));
    }

    /**
     * HoldCo, controlled by Sam, sells 100 units for $700 that cost $1,000 on November 30, 2026. Alex, Sam's spouse,
     * buys 100 on December 5 and dies on December 31, leaving them to Sam (s. 70(6): no trade, her cost his, $650); she
     * sells them for $800 on February 15, 2027. In the loss's period, October 31 to December 30, Alex, the spouse of
     * the person who controls HoldCo (s. 251.1(1)(b)(iii)), acquires identical property and owns it at the period's
     * end: $300 suspended (s. 40(3.4)(a)). It isn't realized at the death: from the end of December 31 Sam owns the
     * substituted property (s. 70(6)(d)) and controls HoldCo, so no 30-day period begins with no affiliated person
     * owning it until she sells: the $300 is HoldCo's loss on February 15, 2027 ((b)(i)). Schedule 6: 2026 nil; 2027
     * -$300. Sam's Schedule 3 for 2027: $800, a $150 gain.
     */
    @Test
    void aSubstituteInheritedByAnAffiliatedPersonKeepsTheLossSuspended() {
        var samControlsHoldco = held("holdco", Map.of("sam", 100));
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-12-31"), person("sam")))
                .corporations(List.of(corporation("holdco")))
                .accounts(List.of(account("holdco-cash", "holdco"), passing("alex-cash", "alex", "sam")))
                .affiliations(List.of(
                        year(2026)
                                .spouses(List.of(spouses("alex", "sam")))
                                .corporations(List.of(samControlsHoldco))
                                .build(),
                        year(2027).corporations(List.of(samControlsHoldco)).build()))
                .holdings(List.of(holding("holdco-cash", "2026-11-01", 100)))
                .trades(List.of(
                        sell("2026-11-30", "holdco-cash", 100, "700", "1000"),
                        buy("2026-12-05", "alex-cash", 100),
                        sell("2027-02-15", "alex-cash", 100, "800", "650")))
                .build());

        assertDispositions(response)
                .containsExactly(disposition("holdco", "0", "0", "300", "0"), disposition("sam", "0", "0", "0", "150"));
        assertRealizations(response).containsExactly(realization("2027-02-15", "300"));
        assertSchedule6(response)
                .containsExactly(
                        schedule6("2026-12-31", "0", "0", "0", "0"),
                        schedule6("2027-12-31", "300", "0", "-300", "-300"));
        assertSchedule3(response).containsExactly(schedule3("sam", 2027, "800", "150"));
    }
}
