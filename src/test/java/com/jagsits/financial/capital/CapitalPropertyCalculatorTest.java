package com.jagsits.financial.capital;

import static com.jagsits.financial.capital.CapitalPropertyTestUtils.X;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.account;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.buy;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.calculate;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.corporation;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.dividend;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.held;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.holding;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.household;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.person;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sale;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sell;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.spouses;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.trust;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.year;
import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.capital.CapitalPropertyRequest.DeemedGain;
import com.jagsits.financial.capital.CapitalPropertyRequest.DividendReceived;
import com.jagsits.financial.capital.CapitalPropertyRequest.DividendReceived.Kind;
import com.jagsits.financial.capital.CapitalPropertyRequest.Property;
import com.jagsits.financial.capital.CapitalPropertyResponse.CostAddition;
import com.jagsits.financial.capital.CapitalPropertyResponse.Schedule3;
import com.jagsits.financial.capital.CapitalPropertyResponse.Schedule6;
import com.jagsits.financial.capital.CapitalPropertyResponse.T3Schedule1;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.PublishedTable;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.BigDecimal;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A person's superficial loss (ITA s. 54 "superficial loss", 40(2)(g)(i)) and what it adds to the substituted
 * property's cost (s. 53(1)(f)), each case worked from the provision it names; the gains the rules leave alone (s.
 * 40(1), 40(3)); and each owner's year on its form. A corporation's and a trust's suspended losses are
 * CapitalPropertySuspendedLossTest's, the affiliated persons CapitalPropertyAffiliationTest's.
 */
class CapitalPropertyCalculatorTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final TrustId FAMILY = TrustId.of("family");

    // s. 54 "superficial loss" (a), (b); s. 40(2)(g)(i); s. 53(1)(f)

    /**
     * 100 units costing $1,000 sold for $700 on January 10 and 100 bought back on January 20, held on February 9, the
     * period's last day: the $300 loss is nil, and added to the cost of the units bought back from that day.
     */
    @Test
    void aLossWithUnitsBoughtBackIsNilAndAddedToTheirCost() {
        var response = calculate(household()
                .holdings(List.of(holding("alex-n", "2025-12-31", 100)))
                .trades(List.of(sell("2026-01-10", "alex-n", 100, "700", "1000"), buy("2026-01-20", "alex-n", 100)))
                .build());

        assertThat(response.dispositions()).singleElement().satisfies(d -> {
            assertThat(d.ownerId()).isEqualTo(ALEX);
            assertThat(d.accountId()).isEqualTo(AccountId.of("alex-n"));
            assertThat(d.date()).isEqualTo(day("2026-01-10"));
            assertThat(d.security()).isEqualTo(X);
            assertThat(d.type()).isEqualTo(Property.Type.SHARE);
            assertThat(d.units()).isEqualByComparingTo("100");
            assertThat(d.proceeds()).isEqualTo(money("700"));
            assertThat(d.adjustedCostBase()).isEqualTo(money("1000"));
            assertThat(d.outlays()).isEqualTo(Money.ZERO);
            assertThat(d.lessDividendsReceived()).isEqualTo(Money.ZERO);
            assertThat(d.superficialLoss()).isEqualTo(money("300"));
            assertThat(d.suspendedLoss()).isEqualTo(Money.ZERO);
            assertThat(d.gainOrLoss()).isEqualTo(Money.ZERO);
        });
        assertThat(response.costAdditions())
                .containsExactly(CostAddition.builder()
                        .ownerId(ALEX)
                        .accountId(AccountId.of("alex-n"))
                        .security(X)
                        .date(day("2026-02-09"))
                        .disposedOn(day("2026-01-10"))
                        .disposedFrom(AccountId.of("alex-n"))
                        .amount(money("300"))
                        .build());
        assertThat(response.suspendedLosses()).isEmpty();
        assertThat(response.schedule3())
                .containsExactly(Schedule3.builder()
                        .personId(ALEX)
                        .year(Year.of(2026))
                        .sharesProceeds(money("700"))
                        .sharesGainOrLoss(Money.ZERO)
                        .bondsProceeds(Money.ZERO)
                        .bondsGainOrLoss(Money.ZERO)
                        .build());
        assertThat(response.schedule6()).isEmpty();
        assertThat(response.t3Schedule1()).isEmpty();
        assertThat(response.engine().version()).isEqualTo("test");
        assertThat(response.warnings()).isEmpty();
    }

    /**
     * s. 40(2)(g)'s "to the extent": 100 units sold at a $400 loss with outlays of $25 more, 40 bought back and held:
     * 40 of the 100 have a substitute, so $170 of the $425 is nil and $255 allowed.
     */
    @Test
    void onlyTheUnitsBoughtBackHoldTheirPartOfTheLossBack() {
        var response = calculate(household()
                .holdings(List.of(holding("alex-n", "2026-05-31", 100)))
                .trades(List.of(
                        sale("2026-06-01", "alex-n", 100, "600", "1000")
                                .outlays(money("25"))
                                .build(),
                        buy("2026-06-15", "alex-n", 40)))
                .build());

        var sold = response.dispositions().getFirst();
        assertThat(sold.outlays()).isEqualTo(money("25"));
        assertThat(sold.superficialLoss()).isEqualTo(money("170"));
        assertThat(sold.gainOrLoss()).isEqualTo(money("-255"));
        assertThat(response.costAdditions())
                .singleElement()
                .satisfies(a -> assertThat(a.amount()).isEqualTo(money("170")));
        assertThat(response.schedule3().getFirst().sharesGainOrLoss()).isEqualTo(money("-255"));
    }

    /** (b): the units bought back are sold again before the period ends, so none is owned at its end. */
    @Test
    void unitsBoughtBackAndSoldWithinThePeriodAreNoSubstitute() {
        var response = calculate(household()
                .holdings(List.of(holding("alex-n", "2026-05-31", 100)))
                .trades(List.of(
                        sell("2026-06-01", "alex-n", 100, "600", "1000"),
                        buy("2026-06-05", "alex-n", 100),
                        sell("2026-06-20", "alex-n", 100, "610", "600")))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(Money.ZERO);
        assertThat(response.dispositions().getFirst().gainOrLoss()).isEqualTo(money("-400"));
        assertThat(response.dispositions().get(1).gainOrLoss()).isEqualTo(money("10"));
        assertThat(response.costAdditions()).isEmpty();
        assertThat(response.schedule3().getFirst().sharesProceeds()).isEqualTo(money("1210"));
        assertThat(response.schedule3().getFirst().sharesGainOrLoss()).isEqualTo(money("-390"));
    }

    /**
     * (a): "the period that begins 30 days before and ends 30 days after the disposition". A sale on March 31: units
     * bought on March 1, 30 days before, or on April 30, 30 days after, are in it; on February 28 or May 1, not.
     */
    @Test
    void thePeriodRunsFromThirtyDaysBeforeToThirtyDaysAfter() {
        assertThat(superficialWithUnitsBoughtOn("2026-03-01")).isEqualTo(money("300"));
        assertThat(superficialWithUnitsBoughtOn("2026-02-28")).isEqualTo(Money.ZERO);
        assertThat(superficialWithUnitsBoughtOn("2026-04-30")).isEqualTo(money("300"));
        assertThat(superficialWithUnitsBoughtOn("2026-05-01")).isEqualTo(Money.ZERO);
    }

    /** Alex holds 100 units, buys 100 more on the day and sells 100 for $700 (cost $1,000) on March 31. */
    private static Money superficialWithUnitsBoughtOn(String date) {
        boolean before = day(date).isBefore(day("2026-03-31"));
        var request = household().holdings(List.of(holding("alex-n", "2026-01-31", 100)));
        var trades = new ArrayList<CapitalPropertyRequest.Trade>();
        if (before) {
            trades.add(buy(date, "alex-n", 100));
        }
        trades.add(sell("2026-03-31", "alex-n", 100, "700", "1000"));
        if (!before) {
            trades.add(buy(date, "alex-n", 100));
        }
        return calculate(request.trades(trades).build())
                .dispositions()
                .getFirst()
                .superficialLoss();
    }

    /**
     * The fewer of the units acquired in the period and those owned at its end: 100 sold at a $500 loss, 60 bought
     * back and 35 of them sold again in the period (at their cost), so 25 are owned at its end: $125 of the loss.
     */
    @Test
    void theSubstituteIsTheFewerOfTheUnitsAcquiredAndThoseOwnedAtThePeriodsEnd() {
        var response = calculate(household()
                .holdings(List.of(holding("alex-n", "2026-05-31", 100)))
                .trades(List.of(
                        sell("2026-06-01", "alex-n", 100, "500", "1000"),
                        buy("2026-06-05", "alex-n", 60),
                        sell("2026-06-20", "alex-n", 35, "175", "175")))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(money("125"));
        assertThat(response.dispositions().getFirst().gainOrLoss()).isEqualTo(money("-375"));
    }

    /** No more units have a substitute than were disposed of: 40 sold at a $200 loss, 100 bought back. */
    @Test
    void noMoreUnitsAreSubstitutedThanWereDisposedOf() {
        var response = calculate(household()
                .holdings(List.of(holding("alex-n", "2026-05-31", 100)))
                .trades(List.of(sell("2026-06-01", "alex-n", 40, "200", "400"), buy("2026-06-10", "alex-n", 100)))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(money("200"));
        assertThat(response.costAdditions())
                .singleElement()
                .satisfies(a -> assertThat(a.amount()).isEqualTo(money("200")));
    }

    /**
     * s. 251.1(1)(a): a spouse's purchase makes the loss superficial, and s. 53(1)(f) adds it to the spouse's cost; not
     * married, the loss is allowed.
     */
    @Test
    void aSpousesPurchaseDeniesTheLossAndTakesItsCost() {
        var trades = household()
                .holdings(List.of(holding("alex-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "alex-n", 100, "700", "1000"), buy("2026-03-15", "sam-n", 100)));

        var unmarried = calculate(trades.build());
        assertThat(unmarried.dispositions().getFirst().superficialLoss()).isEqualTo(Money.ZERO);
        assertThat(unmarried.costAdditions()).isEmpty();

        var married = calculate(trades.affiliations(List.of(
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .build());
        assertThat(married.dispositions().getFirst().superficialLoss()).isEqualTo(money("300"));
        assertThat(married.costAdditions()).singleElement().satisfies(a -> {
            assertThat(a.ownerId()).isEqualTo(SAM);
            assertThat(a.accountId()).isEqualTo(AccountId.of("sam-n"));
            assertThat(a.disposedFrom()).isEqualTo(AccountId.of("alex-n"));
            assertThat(a.date()).isEqualTo(day("2026-03-31"));
        });
    }

    /**
     * s. 251.1(1)(g): a TFSA's trust is affiliated with its holder, so a purchase in it denies the loss; it adds to no
     * taxed cost (the plan's trust acquired the substituted property, T4037).
     */
    @Test
    void aPurchaseInTheSellersRegisteredPlanDeniesTheLossAndAddsToNoCost() {
        var response = calculate(household()
                .holdings(List.of(holding("alex-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "alex-n", 100, "700", "1000"), buy("2026-03-15", "alex-tfsa", 100)))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(money("300"));
        assertThat(response.costAdditions()).isEmpty();
    }

    /** A registered plan's own disposition is no taxpayer's: it has no line and no schedule. */
    @Test
    void aRegisteredPlansSaleIsNoTaxpayersLoss() {
        var response = calculate(household()
                .holdings(List.of(holding("alex-tfsa", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "alex-tfsa", 100, "700", "1000"), buy("2026-03-15", "alex-tfsa", 100)))
                .build());

        assertThat(response.dispositions()).isEmpty();
        assertThat(response.costAdditions()).isEmpty();
        assertThat(response.schedule3()).isEmpty();
    }

    /**
     * s. 53(1)(f) among several holders: a $100.01 loss on 3 units, a unit bought back by Alex in each of two accounts
     * and one by Sam, his spouse. Each holder's part by its units, split at the cent by the largest remainder
     * (docs/model/conventions.md): of the 10,001 cents Alex's 2 of 3 are 6,667 and Sam's 3,334 (her remainder the
     * larger), Alex's then $33.34 and $33.33 across his accounts.
     */
    @Test
    void theCostAddedIsSharedByTheSubstitutedUnitsAtTheCent() {
        var response = calculate(household()
                .affiliations(List.of(
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .holdings(List.of(holding("alex-n", "2026-02-28", 3)))
                .trades(List.of(
                        sell("2026-03-01", "alex-n", 3, "200", "300.01"),
                        buy("2026-03-10", "alex-n", 1),
                        buy("2026-03-11", "alex-2", 1),
                        buy("2026-03-12", "sam-n", 1)))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(money("100.01"));
        assertThat(response.costAdditions())
                .extracting(CostAddition::accountId, CostAddition::amount)
                .containsExactly(
                        tuple(AccountId.of("alex-2"), money("33.33")),
                        tuple(AccountId.of("alex-n"), money("33.34")),
                        tuple(AccountId.of("sam-n"), money("33.34")));
        assertThat(response.costAdditions().stream().map(CostAddition::amount).reduce(Money.ZERO, Money::plus))
                .isEqualTo(money("100.01"));
    }

    /** s. 54 (c): a disposition deemed by s. 70 at a death is never a superficial loss, whoever buys around it. */
    @Test
    void aDispositionDeemedAtADeathIsNeverSuperficial() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-03-01"), person("sam")))
                .accounts(List.of(account("alex-n", "alex"), account("sam-n", "sam")))
                .affiliations(List.of(
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .holdings(List.of(holding("alex-n", "2026-02-28", 100)))
                .trades(List.of(
                        sale("2026-03-01", "alex-n", 100, "700", "1000")
                                .atDeath(true)
                                .build(),
                        buy("2026-02-20", "sam-n", 100)))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(Money.ZERO);
        assertThat(response.dispositions().getFirst().gainOrLoss()).isEqualTo(money("-300"));
        assertThat(response.costAdditions()).isEmpty();
    }

    // s. 40(1), 40(3): what the loss rules leave alone

    /** With no loss, nothing suspended carried in and no winding-up, each taxed disposition's gain is its own. */
    @Test
    void gainsAreEachDispositionsOwn() {
        var response = calculate(household()
                .properties(List.of(Property.builder()
                        .security("BOND")
                        .type(Property.Type.BOND)
                        .build()))
                .trades(List.of(
                        sell("2026-03-01", "alex-n", 100, "1500", "1000"),
                        buy("2026-03-10", "alex-n", 100),
                        sell("2026-04-01", "alex-tfsa", 10, "50", "40"),
                        sale("2026-05-01", "alex-n", 5, "5200", "5000")
                                .security("BOND")
                                .outlays(money("20"))
                                .build(),
                        sell("2026-06-01", "holdco-n", 10, "100.60", "50"),
                        sell("2026-07-01", "family-n", 10, "80", "80")))
                .build());

        assertThat(response.dispositions())
                .extracting(d -> d.accountId().value(), d -> d.gainOrLoss())
                .containsExactly(
                        tuple("alex-n", money("500")),
                        tuple("alex-n", money("180")),
                        tuple("holdco-n", money("50.60")),
                        tuple("family-n", Money.ZERO));
        assertThat(response.dispositions().get(1).type()).isEqualTo(Property.Type.BOND);
        assertThat(response.costAdditions()).isEmpty();
        assertThat(response.suspendedLosses()).isEmpty();
        assertThat(response.schedule3())
                .containsExactly(Schedule3.builder()
                        .personId(ALEX)
                        .year(Year.of(2026))
                        .sharesProceeds(money("1500"))
                        .sharesGainOrLoss(money("500"))
                        .bondsProceeds(money("5200"))
                        .bondsGainOrLoss(money("180"))
                        .build());
        assertThat(response.schedule6())
                .containsExactly(Schedule6.builder()
                        .corporationId(HOLDCO)
                        .year(Year.of(2026))
                        .taxYearEnd(day("2026-12-31"))
                        .suspendedLossesRealized(Money.ZERO)
                        .capitalGainsOrLosses(money("50.60"))
                        .sharesGainOrLoss(money("51"))
                        .bondsGainOrLoss(Money.ZERO)
                        .otherGainOrLoss(Money.ZERO)
                        .build());
        assertThat(response.t3Schedule1())
                .containsExactly(T3Schedule1.builder()
                        .trustId(FAMILY)
                        .year(Year.of(2026))
                        .taxYearEnd(day("2026-12-31"))
                        .suspendedLossesRealized(Money.ZERO)
                        .sharesProceeds(money("80"))
                        .sharesGainOrLoss(Money.ZERO)
                        .bondsProceeds(Money.ZERO)
                        .bondsGainOrLoss(Money.ZERO)
                        .build());
        assertThat(response.engine().tables()).isEmpty();
    }

    /**
     * s. 40(3): a gain deemed where a return of capital took a cost base below nil, a disposition of no units at a nil
     * cost; a registered plan's is no taxpayer's and one of nil is none. Beside a loss the same holds.
     */
    @Test
    void aGainDeemedOnANegativeCostBaseIsADispositionOfNoUnits() {
        var gains = household()
                .deemedGains(List.of(
                        deemedGain("alex-n", "2026-06-30", "12.34"),
                        deemedGain("alex-tfsa", "2026-06-30", "50"),
                        deemedGain("alex-n", "2026-07-31", "0"),
                        deemedGain("family-n", "2026-08-31", "7")));

        for (var request : new CapitalPropertyRequest[] {
            gains.build(),
            gains.trades(List.of(sell("2026-03-01", "sam-n", 1, "1", "2"))).build()
        }) {
            var response = calculate(request);
            assertThat(response.dispositions().stream()
                            .filter(d -> d.units().signum() == 0)
                            .toList())
                    .extracting(d -> d.ownerId().value(), d -> d.date(), d -> d.proceeds(), d -> d.gainOrLoss())
                    .containsExactly(
                            tuple("alex", day("2026-06-30"), money("12.34"), money("12.34")),
                            tuple("family", day("2026-08-31"), money("7"), money("7")));
            assertThat(response.dispositions().stream()
                            .filter(d -> d.units().signum() == 0)
                            .findFirst()
                            .orElseThrow())
                    .satisfies(d -> {
                        assertThat(d.adjustedCostBase()).isEqualTo(Money.ZERO);
                        assertThat(d.outlays()).isEqualTo(Money.ZERO);
                        assertThat(d.lessDividendsReceived()).isEqualTo(Money.ZERO);
                        assertThat(d.superficialLoss()).isEqualTo(Money.ZERO);
                        assertThat(d.suspendedLoss()).isEqualTo(Money.ZERO);
                        assertThat(d.type()).isEqualTo(Property.Type.SHARE);
                        assertThat(d.security()).isEqualTo(X);
                    });
            assertThat(response.schedule3().stream()
                            .filter(s -> s.personId().equals(ALEX))
                            .findFirst()
                            .orElseThrow()
                            .sharesGainOrLoss())
                    .isEqualTo(money("12.34"));
            assertThat(response.t3Schedule1().getFirst().sharesGainOrLoss()).isEqualTo(money("7"));
        }
    }

    private static DeemedGain deemedGain(String account, String date, String amount) {
        return DeemedGain.builder()
                .accountId(AccountId.of(account))
                .security(X)
                .date(day(date))
                .amount(money(amount))
                .build();
    }

    /** A disposition on or before the day an earlier request worked the losses out to only moves units. */
    @Test
    void dispositionsWorkedOutBeforeAreNotAnsweredAgain() {
        var trades = household()
                .lossesWorkedOutThrough(day("2026-03-01"))
                .holdings(List.of(holding("alex-n", "2026-02-27", 300)))
                .trades(List.of(
                        sell("2026-02-28", "alex-n", 100, "900", "1000"),
                        sell("2026-03-01", "alex-n", 100, "1100", "1000"),
                        sell("2026-03-02", "alex-n", 100, "1200", "1000")));

        assertThat(calculate(trades.build()).dispositions())
                .extracting(d -> d.date())
                .containsExactly(day("2026-03-02"));
        // With no loss left to test, the same.
        var gainsOnly = household()
                .lossesWorkedOutThrough(day("2026-03-01"))
                .trades(List.of(
                        sell("2026-03-01", "alex-n", 100, "1100", "1000"),
                        sell("2026-03-02", "alex-n", 100, "1200", "1000")));
        assertThat(calculate(gainsOnly.build()).dispositions())
                .extracting(d -> d.date())
                .containsExactly(day("2026-03-02"));
    }

    // Each owner's year on its form

    /**
     * T2 Schedule 6 is by the corporation's taxation year (s. 249(1)(a)): with a June 30 year end, a sale on June 30,
     * 2026 is in the year ending then and one on July 1 in the year ending June 30, 2027; each row's gain or loss in
     * dollars on its part's line (shares A, bonds C, mutual fund units among other properties D: $49.49 gained is $49
     * and $100.50 lost is $101, half a dollar away from nil), the year's at the cent beside them.
     */
    @Test
    void aCorporationsYearIsItsTaxationYearByPart() {
        var response = calculate(CapitalPropertyRequest.builder()
                .corporations(List.of(CapitalPropertyRequest.Corporation.builder()
                        .id(HOLDCO)
                        .taxYearEnd(MonthDay.parse("--06-30"))
                        .build()))
                .accounts(List.of(account("holdco-n", "holdco")))
                .properties(List.of(
                        Property.builder()
                                .security("BOND")
                                .type(Property.Type.BOND)
                                .build(),
                        Property.builder()
                                .security("FUND")
                                .type(Property.Type.MUTUAL_FUND_UNIT)
                                .build()))
                .trades(List.of(
                        sell("2026-06-30", "holdco-n", 10, "100.50", "50"),
                        sell("2026-06-30", "holdco-n", 10, "100.49", "50"),
                        sale("2026-06-30", "holdco-n", 1, "1000", "990.50")
                                .security("BOND")
                                .build(),
                        sale("2026-07-01", "holdco-n", 1, "500", "450.51")
                                .security("FUND")
                                .build(),
                        sale("2026-07-01", "holdco-n", 1, "400", "500.50")
                                .security("FUND")
                                .build()))
                .build());

        assertThat(response.schedule6())
                .containsExactly(
                        Schedule6.builder()
                                .corporationId(HOLDCO)
                                .year(Year.of(2026))
                                .taxYearEnd(day("2026-06-30"))
                                .suspendedLossesRealized(Money.ZERO)
                                .capitalGainsOrLosses(money("110.49"))
                                .sharesGainOrLoss(money("101"))
                                .bondsGainOrLoss(money("10"))
                                .otherGainOrLoss(Money.ZERO)
                                .build(),
                        Schedule6.builder()
                                .corporationId(HOLDCO)
                                .year(Year.of(2027))
                                .taxYearEnd(day("2027-06-30"))
                                .suspendedLossesRealized(Money.ZERO)
                                .capitalGainsOrLosses(money("-51.01"))
                                .sharesGainOrLoss(Money.ZERO)
                                .bondsGainOrLoss(Money.ZERO)
                                .otherGainOrLoss(money("-52"))
                                .build());
    }

    /** A person's Schedule 3 is by calendar year, each person's own; a trust's bonds on T3 Schedule 1's line 4. */
    @Test
    void aPersonsAndATrustsYearsAreCalendarYears() {
        var response = calculate(household()
                .properties(List.of(Property.builder()
                        .security("BOND")
                        .type(Property.Type.BOND)
                        .build()))
                .trades(List.of(
                        sell("2026-12-31", "alex-n", 10, "100", "60"),
                        sell("2027-01-01", "alex-n", 10, "100", "70"),
                        sell("2027-01-02", "sam-n", 10, "100", "80"),
                        sale("2027-02-01", "family-n", 1, "1000", "900")
                                .security("BOND")
                                .build(),
                        sale("2027-02-02", "family-n", 1, "1000", "950")
                                .security("BOND")
                                .build()))
                .build());

        assertThat(response.schedule3())
                .extracting(Schedule3::personId, Schedule3::year, Schedule3::sharesGainOrLoss)
                .containsExactly(
                        tuple(ALEX, Year.of(2026), money("40")),
                        tuple(ALEX, Year.of(2027), money("30")),
                        tuple(SAM, Year.of(2027), money("20")));
        assertThat(response.t3Schedule1())
                .containsExactly(T3Schedule1.builder()
                        .trustId(FAMILY)
                        .year(Year.of(2027))
                        .taxYearEnd(day("2027-12-31"))
                        .suspendedLossesRealized(Money.ZERO)
                        .sharesProceeds(Money.ZERO)
                        .sharesGainOrLoss(Money.ZERO)
                        .bondsProceeds(money("2000"))
                        .bondsGainOrLoss(money("150"))
                        .build());
    }

    /**
     * s. 104(13.4)(a): a lifetime beneficiary's death ends the trust's taxation year at the end of that day, a new one
     * beginning immediately after: a sale on the day is in the year ending then, one the next day in the year ending
     * December 31, and one the year before in its own calendar year. The day's own s. 104(4) disposition is Form
     * T1055's, not Schedule 1's.
     */
    @Test
    void aLifetimeBeneficiarysDeathEndsTheTrustsYear() {
        var response = calculate(CapitalPropertyRequest.builder()
                .trusts(List.of(CapitalPropertyRequest.Trust.builder()
                        .id(FAMILY)
                        .lifetimeBeneficiaryDateOfDeath(day("2026-06-15"))
                        .build()))
                .accounts(List.of(account("family-n", "family")))
                .trades(List.of(
                        sell("2025-06-15", "family-n", 10, "100", "90"),
                        sell("2026-06-15", "family-n", 10, "100", "80"),
                        sale("2026-06-15", "family-n", 50, "500", "300")
                                .atDeath(true)
                                .build(),
                        sell("2026-06-16", "family-n", 10, "100", "70")))
                .build());

        assertThat(response.dispositions()).hasSize(4);
        assertThat(response.t3Schedule1())
                .extracting(T3Schedule1::year, T3Schedule1::taxYearEnd, T3Schedule1::sharesGainOrLoss)
                .containsExactly(
                        tuple(Year.of(2025), day("2025-12-31"), money("10")),
                        tuple(Year.of(2026), day("2026-06-15"), money("20")),
                        tuple(Year.of(2026), day("2026-12-31"), money("30")));
    }

    /** The calculator reads the capital property rules' table whenever it tests losses, suspended losses or wind-ups. */
    @Test
    void theRulesTableIsTheCalculatorsOwn() {
        var calculator = CapitalPropertyTestUtils.calculator();
        assertThat(calculator.tablesUsed(Year.of(2026))).isNotNull().isNotEqualTo(TablesUsed.NONE);
        assertThat(calculator.tablesUsed(Year.of(2026))).isEqualTo(calculator.tablesUsed(Year.of(2031)));
        assertThat(CapitalPropertyTestUtils.RULES.superficialLossPeriodEnd(day("2026-01-10")))
                .isEqualTo(day("2026-02-09"));
    }

    /** A corporation the seller controls is affiliated with them (s. 251.1(1)(b)(i)), and takes the cost. */
    @Test
    void aControlledCorporationsPurchaseTakesTheCost() {
        var response = calculate(household()
                .affiliations(List.of(year(2026)
                        .corporations(List.of(held("holdco", Map.of("alex", 51))))
                        .build()))
                .holdings(List.of(holding("alex-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "alex-n", 100, "700", "1000"), buy("2026-03-15", "holdco-n", 100)))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(money("300"));
        assertThat(response.costAdditions())
                .singleElement()
                .satisfies(a -> assertThat(a.ownerId()).isEqualTo(HOLDCO));
    }

    // s. 112(3): a share's loss less the dividends received on it

    /**
     * (a): a person's $6,000 loss less the lesser of (i) their capital dividends, $1,500, and (ii) the loss less their
     * taxable dividends, $6,000 - $2,000: $4,500 left. A life insurance capital dividend is a corporation's to count
     * ((b)(iii)), and a capital dividend (3.01) leaves out (5% or less of each class, the shares owned 365 days) isn't
     * counted.
     */
    @Test
    void aPersonsLossIsLessTheirCapitalDividends() {
        var response = calculate(household()
                .trades(List.of(sale("2026-03-02", "alex-n", 100, "4000", "10000")
                        .dividendsReceived(List.of(
                                dividend(Kind.CAPITAL, "1500").build(),
                                dividend(Kind.TAXABLE, "2000").build(),
                                dividend(Kind.LIFE_INSURANCE_CAPITAL, "900").build(),
                                dividend(Kind.CAPITAL, "700")
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .ownedSince(day("2025-03-02"))
                                        .build()))
                        .build()))
                .build());

        var sold = response.dispositions().getFirst();
        assertThat(sold.lessDividendsReceived()).isEqualTo(money("1500"));
        assertThat(sold.gainOrLoss()).isEqualTo(money("-4500"));
        assertThat(response.engine().tables())
                .extracting(PublishedTable::type)
                .containsExactly(ReferenceTable.Type.CAPITAL_PROPERTY_RULES);
    }

    /**
     * (b): a corporation's $7,000 loss less its taxable dividends to the extent deductible under s. 112 ($2,500 of
     * $4,000; one with no part given, whole), capital dividends and life insurance capital dividends. (3.01) leaves a
     * qualified dividend out where 5% or less was owned and the shares were owned throughout the 365 days: a s. 84(3)
     * dividend is qualified only from another private corporation ((6.1)(b)(ii)), so one that isn't counts whatever
     * was owned.
     */
    @Test
    void aCorporationsLossIsLessTheDividendsItReceived() {
        var kind = Kind.TAXABLE;
        var response = calculate(household()
                .trades(List.of(sale("2026-03-02", "holdco-n", 100, "3000", "10000")
                        .dividendsReceived(List.of(
                                dividend(kind, "4000")
                                        .deductibleUnderSection112(money("2500"))
                                        .build(),
                                dividend(kind, "100").build(),
                                dividend(Kind.CAPITAL, "1000").build(),
                                dividend(Kind.LIFE_INSURANCE_CAPITAL, "500").build(),
                                // Left out: 5% or less, owned throughout the 365 days.
                                dividend(kind, "10")
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .ownedSince(day("2025-03-02"))
                                        .build(),
                                // Counted: owned a day short of them.
                                dividend(kind, "20")
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .ownedSince(day("2025-03-03"))
                                        .build(),
                                // A s. 84(3) dividend from another private corporation is qualified, and left out.
                                dividend(kind, "40")
                                        .receivedUnderSubsection84_3(true)
                                        .paidByAPrivateCorporation(true)
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .ownedSince(day("2025-03-02"))
                                        .build(),
                                // One that isn't qualified counts.
                                dividend(kind, "80")
                                        .receivedUnderSubsection84_3(true)
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .ownedSince(day("2025-03-02"))
                                        .build()))
                        .build()))
                .build());

        var sold = response.dispositions().getFirst();
        assertThat(sold.lessDividendsReceived()).isEqualTo(money("4200"));
        assertThat(sold.gainOrLoss()).isEqualTo(money("-2800"));
        assertThat(response.schedule6().getFirst().sharesGainOrLoss()).isEqualTo(money("-2800"));
    }

    /**
     * s. 112(3.2)(b): a trust's $6,000 loss less the taxable dividends it designated to a corporation, the rules'
     * table then read. For a disposition s. 104(4) deems, at the end of its day, the 365 days end with the day:
     * shares acquired on the day 364 days before were owned throughout them, so a designated dividend with 5% or
     * less owned is left out by (3.32); acquired a day later, it counts.
     */
    @Test
    void aTrustsLossIsLessTheDividendsItDesignatedToACorporation() {
        var kind = Kind.TAXABLE;
        var response = calculate(household()
                .trades(List.of(
                        sale("2026-03-02", "family-n", 100, "4000", "10000")
                                .atDeath(true)
                                .dividendsReceived(List.of(
                                        dividend(kind, "1000")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .build(),
                                        dividend(kind, "300")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .ownedSince(day("2025-03-03"))
                                                .build(),
                                        dividend(kind, "50")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .ownedSince(day("2025-03-04"))
                                                .build()))
                                .build(),
                        sale("2026-04-01", "family-n", 100, "4000", "10000")
                                .dividendsReceived(List.of(
                                        dividend(kind, "300")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .ownedSince(day("2025-04-01"))
                                                .build(),
                                        dividend(kind, "50")
                                                .designatedToACorporationPartnershipOrTrust(true)
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .ownedSince(day("2025-04-02"))
                                                .build()))
                                .build()))
                .build());

        assertThat(response.dispositions().getFirst().lessDividendsReceived()).isEqualTo(money("1050"));
        assertThat(response.dispositions().getFirst().gainOrLoss()).isEqualTo(money("-4950"));
        assertThat(response.dispositions().get(1).lessDividendsReceived()).isEqualTo(money("50"));
        assertThat(response.engine().tables()).isNotEmpty();
        // Only the sale is on Schedule 1: the deemed disposition is Form T1055's.
        assertThat(response.t3Schedule1().getFirst().sharesGainOrLoss()).isEqualTo(money("-5950"));
    }

    // Whose an account's disposition is, after a death it passes at (s. 70(5)(b))

    /**
     * An account its owner's death passes on is its taker's from the day after: with only gains to report, Alex's
     * sale before his death and the disposition deemed at it are his, the sale after it and a gain deemed on a
     * negative cost base then are Sam's.
     */
    @Test
    void afterADeathAnAccountsGainsAreItsTakers() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-15"), person("sam"), person("kit")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("alex-n"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .build(),
                        account("kit-n", "kit")))
                .trades(List.of(
                        sell("2026-06-01", "alex-n", 10, "110", "100"),
                        sale("2026-06-15", "alex-n", 90, "990", "900")
                                .atDeath(true)
                                .build(),
                        sale("2026-06-15", "kit-n", 5, "55", "50").atDeath(true).build(),
                        sell("2026-06-16", "alex-n", 90, "1000", "990")))
                .deemedGains(List.of(deemedGain("alex-n", "2026-06-15", "3"), deemedGain("alex-n", "2026-06-16", "4")))
                .build());

        assertThat(response.dispositions())
                .extracting(d -> d.date(), d -> d.ownerId().value(), d -> d.gainOrLoss())
                .containsExactly(
                        tuple(day("2026-06-01"), "alex", money("10")),
                        tuple(day("2026-06-15"), "alex", money("90")),
                        tuple(day("2026-06-15"), "kit", money("5")),
                        tuple(day("2026-06-16"), "sam", money("10")),
                        tuple(day("2026-06-15"), "alex", money("3")),
                        tuple(day("2026-06-16"), "sam", money("4")));
        assertThat(response.schedule3())
                .extracting(Schedule3::personId, Schedule3::sharesGainOrLoss)
                .containsExactly(
                        tuple(ALEX, money("103")), tuple(PersonId.of("kit"), money("5")), tuple(SAM, money("14")));
    }

    /**
     * Statements after the opening only say what an account held then; an account that held nothing at a death passes
     * nothing, and one that never held a security held none of it.
     */
    @Test
    void holdingsOfNothingAreNoAcquisitions() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-15"), person("sam")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("alex-n"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .build(),
                        account("sam-n", "sam")))
                .affiliations(List.of(
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .holdings(List.of(
                        holding("alex-n", "2026-02-28", 0),
                        holding("sam-n", "2026-02-28", 100),
                        holding("sam-n", "2026-06-05", 0)))
                .trades(List.of(sell("2026-06-01", "sam-n", 100, "700", "1000")))
                .build());

        // Sam's loss two weeks before Alex's death: his empty account passes her nothing to substitute for it.
        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(Money.ZERO);
        assertThat(response.dispositions().getFirst().gainOrLoss()).isEqualTo(money("-300"));
    }

    /**
     * On a day an account passes at two deaths, its deemed dispositions are in the order of those deaths, each the
     * deceased's whose death deems it: Alex's account passes to Sam, who dies later the same day, and from her to Kit;
     * the first is Alex's, the second Sam's. Passing on different days, the disposition at Sam's death is hers.
     */
    @Test
    void aDeemedDispositionIsTheDeceasedsWhoseDeathDeemsIt() {
        var sameDay = calculate(chain("2026-06-15")
                .trades(List.of(
                        sale("2026-06-15", "alex-n", 100, "1100", "1000")
                                .atDeath(true)
                                .build(),
                        sale("2026-06-15", "alex-n", 100, "1150", "1100")
                                .atDeath(true)
                                .build(),
                        // One more than the day's deaths is the last deceased's.
                        sale("2026-06-15", "alex-n", 1, "12", "11")
                                .atDeath(true)
                                .build(),
                        sell("2026-06-16", "alex-n", 100, "1175", "1150")))
                .build());
        assertThat(sameDay.dispositions())
                .extracting(d -> d.ownerId().value(), d -> d.gainOrLoss())
                .containsExactly(
                        tuple("alex", money("100")),
                        tuple("sam", money("50")),
                        tuple("sam", money("1")),
                        tuple("kit", money("25")));

        var later = calculate(chain("2026-09-01")
                .trades(List.of(
                        sale("2026-06-15", "alex-n", 100, "1100", "1000")
                                .atDeath(true)
                                .build(),
                        sell("2026-07-01", "alex-n", 10, "120", "110"),
                        sale("2026-09-01", "alex-n", 90, "1080", "990")
                                .atDeath(true)
                                .build()))
                .build());
        assertThat(later.dispositions())
                .extracting(d -> d.ownerId().value(), d -> d.gainOrLoss())
                .containsExactly(tuple("alex", money("100")), tuple("sam", money("10")), tuple("sam", money("90")));
    }

    /** Alex dies June 15, his account passing to Sam, who dies on the day given, and from her to Kit. */
    private static CapitalPropertyRequest.CapitalPropertyRequestBuilder chain(String samDies) {
        return CapitalPropertyRequest.builder()
                .people(List.of(person("kit"), person("sam", samDies), person("alex", "2026-06-15")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("alex-n"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .acquiredAtLaterDeaths(List.of(CapitalPropertyRequest.LaterDeath.builder()
                                        .deceasedId(SAM)
                                        .acquiredById(PartyId.of("kit"))
                                        .build()))
                                .build(),
                        account("kit-n", "kit")));
    }

    /**
     * An account passes only at the deaths its own takers die at: Alex's passed to Sam in January; Kit's passes to her
     * on June 15. Sam's loss of June 1 on her own units finds no acquisition in its period but Kit's 5 units: 5 of the
     * 100 sold, $15 of the $300; the 100 she took from Alex in January are no acquisition of June's.
     */
    @Test
    void anAccountPassesOnlyAtItsOwnTakersDeaths() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-01-15"), person("kit", "2026-06-15"), person("sam")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("alex-n"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .build(),
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("kit-n"))
                                .ownerId(PartyId.of("kit"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .build(),
                        account("sam-n", "sam")))
                .holdings(List.of(
                        holding("alex-n", "2025-12-31", 100),
                        holding("sam-n", "2025-12-31", 100),
                        // A statement after the first trade: what Kit's account holds when it passes.
                        holding("kit-n", "2026-06-05", 5)))
                .trades(List.of(sell("2026-06-01", "sam-n", 100, "700", "1000")))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(money("15"));
        assertThat(response.costAdditions()).singleElement().satisfies(a -> {
            assertThat(a.accountId()).isEqualTo(AccountId.of("kit-n"));
            assertThat(a.ownerId()).isEqualTo(SAM);
            assertThat(a.amount()).isEqualTo(money("15"));
        });
    }

    /** The cost additions are in the order of their owners, then of their accounts. */
    @Test
    void costAdditionsAreByOwnerThenAccount() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex"), person("sam")))
                .accounts(List.of(account("z-alex", "alex"), account("y-alex", "alex"), account("a-sam", "sam")))
                .affiliations(List.of(
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .holdings(List.of(holding("z-alex", "2026-02-28", 30)))
                .trades(List.of(
                        sell("2026-03-01", "z-alex", 30, "0", "300"),
                        buy("2026-03-05", "a-sam", 10),
                        buy("2026-03-06", "z-alex", 10),
                        buy("2026-03-07", "y-alex", 10)))
                .build());

        assertThat(response.costAdditions())
                .extracting(a -> a.accountId().value(), CostAddition::amount)
                .containsExactly(
                        tuple("y-alex", money("100")), tuple("z-alex", money("100")), tuple("a-sam", money("100")));
    }

    /** Each corporation's and each trust's year is its own: its year end, its lifetime beneficiary's death. */
    @Test
    void eachOwnersYearIsItsOwn() {
        var response = calculate(CapitalPropertyRequest.builder()
                .corporations(List.of(
                        corporation("opco"),
                        CapitalPropertyRequest.Corporation.builder()
                                .id(HOLDCO)
                                .taxYearEnd(MonthDay.parse("--03-31"))
                                .build()))
                .trusts(List.of(
                        trust("other"),
                        CapitalPropertyRequest.Trust.builder()
                                .id(FAMILY)
                                .lifetimeBeneficiaryDateOfDeath(day("2026-08-31"))
                                .build()))
                .accounts(List.of(
                        account("holdco-n", "holdco"),
                        account("opco-n", "opco"),
                        account("family-n", "family"),
                        account("other-n", "other")))
                .trades(List.of(
                        sell("2026-06-01", "holdco-n", 1, "20", "10"),
                        sell("2026-06-01", "opco-n", 1, "30", "10"),
                        sell("2026-06-01", "family-n", 1, "40", "10"),
                        sell("2026-06-01", "other-n", 1, "50", "10")))
                .build());

        assertThat(response.schedule6())
                .extracting(s -> s.corporationId().value(), Schedule6::taxYearEnd)
                .containsExactly(tuple("holdco", day("2027-03-31")), tuple("opco", day("2026-12-31")));
        assertThat(response.t3Schedule1())
                .extracting(s -> s.trustId().value(), T3Schedule1::taxYearEnd)
                .containsExactly(tuple("family", day("2026-08-31")), tuple("other", day("2026-12-31")));
    }

    /**
     * What an account holds when it passes is its last statement's and its trades since, whatever the security's
     * history: with no opening holding of X anywhere (each account's first statement comes after the first trade, of
     * another security), Kit's 5 units pass to Sam at his death and are her acquisition then.
     */
    @Test
    void aStatementAfterTheFirstTradeIsWhatPassesAtADeath() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("kit", "2026-06-15"), person("sam")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("kit-n"))
                                .ownerId(PartyId.of("kit"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .build(),
                        account("sam-n", "sam")))
                .holdings(List.of(holding("sam-n", "2026-05-02", 100), holding("kit-n", "2026-05-02", 5)))
                .trades(List.of(
                        CapitalPropertyRequest.Acquisition.builder()
                                .date(day("2026-05-01"))
                                .accountId(AccountId.of("sam-n"))
                                .security("Z")
                                .units(BigDecimal.ONE)
                                .build(),
                        sell("2026-06-01", "sam-n", 100, "700", "1000")))
                .build());

        assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(money("15"));
    }

    /**
     * T2 Schedule 6 line 160 ("Total adjustment under subsection 112(3) to all losses identified in column 8") and line
     * A (total of column 8 plus line 160): two share dispositions each with proceeds $100.00, ACB $110.40 (column 8
     * -$10.40, rounded to -$10 each = -$20) and $0.40 of s. 112(3) taxable dividends received (total $0.80, rounded to
     * $1 on line 160). Line A is -$20 + $1 = -$19, while the exact s. 39(1) capitalGainsOrLosses stays -$20.00.
     */
    @Test
    void schedule6WritesLine160AndLineAAddsColumn8PlusLine160() {
        var response = calculate(household()
                .trades(List.of(
                        sale("2026-03-01", "holdco-n", 10, "100", "110.40")
                                .dividendsReceived(List.of(DividendReceived.builder()
                                        .kind(Kind.TAXABLE)
                                        .amount(money("0.40"))
                                        .build()))
                                .build(),
                        sale("2026-04-01", "holdco-n", 10, "100", "110.40")
                                .dividendsReceived(List.of(DividendReceived.builder()
                                        .kind(Kind.TAXABLE)
                                        .amount(money("0.40"))
                                        .build()))
                                .build()))
                .build());

        assertThat(response.schedule6()).singleElement().satisfies(s -> {
            assertThat(s.capitalGainsOrLosses()).isEqualTo(money("-20.00"));
            assertThat(s.section112Adjustment()).isEqualTo(money("1"));
            assertThat(s.sharesGainOrLoss()).isEqualTo(money("-19"));
        });
    }
}
