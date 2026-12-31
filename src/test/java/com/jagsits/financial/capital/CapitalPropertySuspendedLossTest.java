package com.jagsits.financial.capital;

import static com.jagsits.financial.capital.CapitalPropertyTestUtils.X;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.account;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.buy;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.calculate;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.corporation;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.held;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.holding;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.household;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.person;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sale;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sell;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.shareClass;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.shares;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.spouses;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.windingUp;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.year;
import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.capital.CapitalPropertyRequest.Owned;
import com.jagsits.financial.capital.CapitalPropertyRequest.Property;
import com.jagsits.financial.capital.CapitalPropertyRequest.Unrealized;
import com.jagsits.financial.capital.CapitalPropertyRequest.WindingUp;
import com.jagsits.financial.capital.CapitalPropertyResponse.Realization;
import com.jagsits.financial.capital.CapitalPropertyResponse.Schedule6;
import com.jagsits.financial.capital.CapitalPropertyResponse.SuspendedLoss;
import com.jagsits.financial.capital.CapitalPropertyResponse.SuspendedLoss.AffiliatedOwners;
import com.jagsits.financial.capital.CapitalPropertyResponse.T3Schedule1;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A corporation's and a trust's suspended loss (ITA s. 40(3.3), (3.4)(a)) and each time s. 40(3.4)(b) realizes it: the
 * start of a 30-day period throughout which no affiliated person owns the substituted property or identical property
 * acquired after the day 31 days before it ((i)), or a winding-up beginning ((v)(B)), a parent continuing its subsidiary
 * (s. 88(1)(e.2), 87(2)(g.3)). Each case is worked from the provision it names, by the day: a period begins just after
 * a trade or at a day's first instant, and runs through its 29th day after.
 */
class CapitalPropertySuspendedLossTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final TrustId FAMILY = TrustId.of("family");

    private static CapitalPropertyRequest.YearAffiliations alexControlsHoldco(int year) {
        return year(year)
                .corporations(List.of(held("holdco", Map.of("alex", 51))))
                .build();
    }

    private static Realization realization(String date, PartyId transferor, String loss) {
        return Realization.builder()
                .date(day(date))
                .transferorId(transferor)
                .loss(money(loss))
                .build();
    }

    /** HoldCo holds 100, sells them for $500 (cost $1,000) on March 1 and buys 100 back on March 10. */
    private static CapitalPropertyRequest.CapitalPropertyRequestBuilder soldAndBoughtBack(
            CapitalPropertyRequest.Trade... extra) {
        return household()
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(Stream.concat(
                                Stream.of(
                                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                                        buy("2026-03-10", "holdco-n", 100)),
                                Arrays.stream(extra))
                        .toList());
    }

    // s. 40(3.3), (3.4)(a): suspended, with no cost added

    /**
     * HoldCo's $500 loss is nil where it buys the units back in the period and owns them at its end, and no cost is
     * added (s. 53(1)(f) is a superficial loss's alone, s. 54 (h)); while it holds them, nothing is realized.
     */
    @Test
    void aCorporationsLossIsSuspendedWhileItHoldsTheUnitsBoughtBack() {
        var response = calculate(soldAndBoughtBack().build());

        assertThat(response.dispositions()).singleElement().satisfies(d -> {
            assertThat(d.ownerId()).isEqualTo(HOLDCO);
            assertThat(d.superficialLoss()).isEqualTo(Money.ZERO);
            assertThat(d.suspendedLoss()).isEqualTo(money("500"));
            assertThat(d.gainOrLoss()).isEqualTo(Money.ZERO);
        });
        assertThat(response.costAdditions()).isEmpty();
        assertThat(response.suspendedLosses())
                .containsExactly(SuspendedLoss.builder()
                        .transferorId(HOLDCO)
                        .security(X)
                        .type(Property.Type.SHARE)
                        .disposedOn(day("2026-03-01"))
                        .loss(money("500"))
                        .realizations(List.of())
                        .states(List.of())
                        .affiliatedOwners(List.of())
                        .build());
        assertThat(response.schedule6())
                .containsExactly(Schedule6.builder()
                        .corporationId(HOLDCO)
                        .year(Year.of(2026))
                        .taxYearEnd(day("2026-12-31"))
                        .suspendedLossesRealized(Money.ZERO)
                        .capitalGainsOrLosses(Money.ZERO)
                        .sharesGainOrLoss(Money.ZERO)
                        .bondsGainOrLoss(Money.ZERO)
                        .otherGainOrLoss(Money.ZERO)
                        .build());
    }

    /**
     * (b)(i): it sells everything on September 1 (for $580, cost $500) and buys nothing for 30 days, so a period
     * begins just after the sale and the loss is HoldCo's immediately before: September 1. The year's Schedule 6: $80
     * gained less the $500, the $420 the trades lost together.
     */
    @Test
    void theLossIsRealizedWhenThePeriodBeginsWithNothingOwned() {
        var response = calculate(soldAndBoughtBack(sell("2026-09-01", "holdco-n", 100, "580", "500"))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-09-01", HOLDCO, "500"));
        assertThat(response.schedule6())
                .containsExactly(Schedule6.builder()
                        .corporationId(HOLDCO)
                        .year(Year.of(2026))
                        .taxYearEnd(day("2026-12-31"))
                        .suspendedLossesRealized(money("500"))
                        .capitalGainsOrLosses(money("-420"))
                        .sharesGainOrLoss(money("-420"))
                        .bondsGainOrLoss(Money.ZERO)
                        .otherGainOrLoss(Money.ZERO)
                        .build());
    }

    /** A bond's or a mutual fund unit's loss realized goes on its own part of Schedule 6 (C, D). */
    @Test
    void aLossRealizedIsOnItsPropertysPart() {
        for (var type : List.of(Property.Type.BOND, Property.Type.MUTUAL_FUND_UNIT)) {
            var response = calculate(soldAndBoughtBack(sell("2026-09-01", "holdco-n", 100, "500", "500"))
                    .properties(
                            List.of(Property.builder().security(X).type(type).build()))
                    .build());

            assertThat(response.suspendedLosses().getFirst().type()).isEqualTo(type);
            var schedule = response.schedule6().getFirst();
            assertThat(schedule.sharesGainOrLoss()).isEqualTo(Money.ZERO);
            assertThat(schedule.bondsGainOrLoss()).isEqualTo(type == Property.Type.BOND ? money("-500") : Money.ZERO);
            assertThat(schedule.otherGainOrLoss())
                    .isEqualTo(type == Property.Type.MUTUAL_FUND_UNIT ? money("-500") : Money.ZERO);
        }
    }

    /**
     * (b)(i)(B), unit by unit: 10 units bought again on September 20, 19 days after selling out, are identical
     * property "acquired after the day that is 31 days before the period begins" for the period beginning September 1,
     * so 10 of the 100 units' periods don't begin then and 90 units' loss, $450, is realized. For a period beginning
     * October 21 they were acquired on that day (September 20), not after it, and they aren't the substituted
     * property, so the last $50 is HoldCo's immediately before: October 20.
     */
    @Test
    void unitsBoughtAgainKeepTheirShareSuspendedForThirtyOneDays() {
        var response = calculate(
                soldAndBoughtBack(sell("2026-09-01", "holdco-n", 100, "500", "500"), buy("2026-09-20", "holdco-n", 10))
                        .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-09-01", HOLDCO, "450"), realization("2026-10-20", HOLDCO, "50"));
    }

    /**
     * The 30 days: sold out on September 1, a period runs through September 30. Units bought on September 30 are owned
     * in it, so nothing is realized then; bought on October 1, the period is clear and the loss realized September 1.
     */
    @Test
    void aPeriodIsThirtyDaysFromItsStart() {
        assertThat(calculate(soldAndBoughtBack(
                                        sell("2026-09-01", "holdco-n", 100, "500", "500"),
                                        buy("2026-10-01", "holdco-n", 100))
                                .build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .containsExactly(realization("2026-09-01", HOLDCO, "500"));

        var boughtOnTheThirtiethDay = soldAndBoughtBack(
                sell("2026-09-01", "holdco-n", 100, "500", "500"), buy("2026-09-30", "holdco-n", 100));
        // Held on: for a period beginning October 31 the units were acquired on the day 31 days before, not after.
        assertThat(calculate(boughtOnTheThirtiethDay.build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .containsExactly(realization("2026-10-30", HOLDCO, "500"));
    }

    /**
     * The substituted property is owned by an affiliated person: Alex, who controls HoldCo (s. 251.1(1)(b)(i)), buys
     * the units; the loss is suspended (and adds nothing to his cost) until he sells them. Sam, affiliated with
     * neither, buying changes nothing.
     */
    @Test
    void anAffiliatedPersonsUnitsKeepTheLossSuspended() {
        var trades = household()
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)));
        var initialTrades = List.<CapitalPropertyRequest.Trade>of(
                sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                buy("2026-03-10", "alex-n", 100),
                buy("2026-03-11", "sam-n", 100));

        var held = calculate(trades.trades(initialTrades).build());
        assertThat(held.dispositions().getFirst().suspendedLoss()).isEqualTo(money("500"));
        assertThat(held.costAdditions()).isEmpty();
        assertThat(held.suspendedLosses().getFirst().realizations()).isEmpty();

        var withSale = new ArrayList<>(initialTrades);
        withSale.add(sell("2026-07-15", "alex-n", 100, "600", "500"));
        var sold = calculate(trades.trades(withSale).build());
        assertThat(sold.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-07-15", HOLDCO, "500"));
        // Alex's gain is his own, on his Schedule 3; the loss realized is HoldCo's.
        assertThat(sold.schedule3().getFirst().sharesGainOrLoss()).isEqualTo(money("100"));
        assertThat(sold.schedule6().getFirst().capitalGainsOrLosses()).isEqualTo(money("-500"));
    }

    /**
     * s. 40(3.3)(b): the substituted property is what "the transferor or a person affiliated with the transferor
     * acquires" in the period. Sam buys 100 on December 10, 2025, when no one affiliates her with HoldCo; from 2026
     * she is Alex's spouse, so affiliated with HoldCo ((b)(iii)). HoldCo sells the units it bought back on February
     * 15, 2026. Sam's units aren't the substituted property, and as identical property they were acquired before
     * January 15, the day 31 days before the period begins: the loss is HoldCo's on February 15.
     */
    @Test
    void unitsAcquiredByAPersonNotAffiliatedThenAreNotTheSubstitutedProperty() {
        var response = calculate(household()
                .affiliations(List.of(
                        alexControlsHoldco(2025),
                        year(2026)
                                .corporations(List.of(held("holdco", Map.of("alex", 51))))
                                .spouses(List.of(spouses("alex", "sam")))
                                .build()))
                .holdings(List.of(holding("holdco-n", "2025-11-30", 100)))
                .trades(List.of(
                        sell("2025-12-01", "holdco-n", 100, "500", "1000"),
                        buy("2025-12-05", "holdco-n", 100),
                        buy("2025-12-10", "sam-n", 100),
                        sell("2026-02-15", "holdco-n", 100, "500", "500")))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(money("500"));
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-02-15", HOLDCO, "500"));
    }

    /**
     * Had Sam bought on January 20, 2026, affiliated by then and within 31 days of the period's start, her units are
     * identical property that keeps the loss suspended ((i)(B)), until they age: for a period beginning February 20
     * they were acquired on the day 31 days before, so the loss is HoldCo's on February 19.
     */
    @Test
    void identicalPropertyAnAffiliatedPersonAcquiredInTheLastThirtyOneDaysKeepsItSuspended() {
        var response = calculate(household()
                .affiliations(List.of(
                        alexControlsHoldco(2025),
                        year(2026)
                                .corporations(List.of(held("holdco", Map.of("alex", 51))))
                                .spouses(List.of(spouses("alex", "sam")))
                                .build()))
                .holdings(List.of(holding("holdco-n", "2025-11-30", 100)))
                .trades(List.of(
                        sell("2025-12-01", "holdco-n", 100, "500", "1000"),
                        buy("2025-12-05", "holdco-n", 100),
                        buy("2026-01-20", "sam-n", 100),
                        sell("2026-02-15", "holdco-n", 100, "500", "500")))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-02-19", HOLDCO, "500"));
    }

    /**
     * s. 251.1(1)(b)(i) by the year: Alex controls HoldCo in 2026 and holds the units it sold; in 2027 no one controls
     * it, so at the year's first instant no affiliated person owns the substituted property, and the loss is HoldCo's
     * immediately before: December 31, 2026.
     */
    @Test
    void affiliationEndingAtAYearsStartRealizesTheLossTheDayBefore() {
        var response = calculate(household()
                .affiliations(List.of(
                        alexControlsHoldco(2026),
                        year(2027)
                                .corporations(List.of(held("holdco", Map.of("alex", 50))))
                                .build()))
                .holdings(List.of(holding("holdco-n", "2026-10-31", 100)))
                .trades(List.of(sell("2026-11-01", "holdco-n", 100, "700", "1000"), buy("2026-11-05", "alex-n", 100)))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-12-31", HOLDCO, "300"));
        assertThat(response.schedule6())
                .extracting(Schedule6::year, Schedule6::suspendedLossesRealized)
                .containsExactly(tuple(Year.of(2026), money("300")));
    }

    /**
     * No one is affiliated with the dead (s. 251.1(1) tests the living; they own nothing, s. 70(5)): Alex, who
     * controls HoldCo and holds the units it sold, dies on June 15; a period begins at the next day's first instant
     * with his units no affiliated person's, so the loss is HoldCo's on June 15.
     */
    @Test
    void anAffiliatedHoldersDeathRealizesTheLoss() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-15")))
                .corporations(List.of(corporation("holdco")))
                .accounts(List.of(account("alex-n", "alex"), account("holdco-n", "holdco")))
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "holdco-n", 100, "500", "1000"), buy("2026-03-10", "alex-n", 100)))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-15", HOLDCO, "500"));
    }

    /**
     * Part of the units go: HoldCo sells 100 at a $300.01 loss, buys 100 back, then sells 33 on June 1 and the other 67
     * on August 1. What stays suspended after June 1 is the 67 units' share at the cent, $201.01 (67% of $300.01 is
     * $201.0067), so $99.00 is realized then and $201.01 on August 1: the parts add up to the loss.
     */
    @Test
    void theUnitsThatGoRealizeTheirShareAtTheCent() {
        var response = calculate(household()
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "699.99", "1000"),
                        buy("2026-03-10", "holdco-n", 100),
                        sell("2026-06-01", "holdco-n", 33, "231", "231"),
                        sell("2026-08-01", "holdco-n", 67, "469", "469")))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-01", HOLDCO, "99"), realization("2026-08-01", HOLDCO, "201.01"));
    }

    /**
     * Only the units with a substitute are suspended: 100 sold at a $500 loss, 40 bought back: $200 suspended and $300
     * allowed on the day; the 40 sold on September 1 realize the $200.
     */
    @Test
    void onlyTheUnitsBoughtBackAreSuspended() {
        var response = calculate(household()
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        buy("2026-03-10", "holdco-n", 40),
                        sell("2026-09-01", "holdco-n", 40, "200", "200")))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(money("200"));
        assertThat(response.dispositions().getFirst().gainOrLoss()).isEqualTo(money("-300"));
        assertThat(response.suspendedLosses().getFirst().loss()).isEqualTo(money("200"));
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-09-01", HOLDCO, "200"));
        assertThat(response.schedule6().getFirst().capitalGainsOrLosses()).isEqualTo(money("-500"));
    }

    /**
     * The substituted property is told apart by account: Alex buys HoldCo's units into one account and sells them all
     * from it on June 1; the 100 he has held long in another account were acquired neither in the period nor in the 31
     * days before, so the period begins and the loss is HoldCo's on June 1.
     */
    @Test
    void unitsHeldLongInAnotherAccountAreNotTheSubstitutedProperty() {
        var response = calculate(household()
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2025-12-31", 100), holding("alex-2", "2025-12-31", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        buy("2026-03-10", "alex-n", 100),
                        sell("2026-06-01", "alex-n", 100, "500", "500")))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-01", HOLDCO, "500"));
    }

    /** s. 54 (c) through s. 40(3.3)(a): a trust's s. 104(4) disposition is never suspended. */
    @Test
    void aTrustsDeemedDispositionIsNeverSuspended() {
        var response = calculate(household()
                .holdings(List.of(holding("family-n", "2026-02-28", 100)))
                .trades(List.of(
                        sale("2026-03-01", "family-n", 100, "500", "1000")
                                .atDeath(true)
                                .build(),
                        buy("2026-03-10", "family-n", 100)))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(Money.ZERO);
        assertThat(response.dispositions().getFirst().gainOrLoss()).isEqualTo(money("-500"));
        assertThat(response.suspendedLosses()).isEmpty();
        // Form T1055's, not Schedule 1's.
        assertThat(response.t3Schedule1()).isEmpty();
    }

    /**
     * s. 104(4): the trust is deemed "to have reacquired the property immediately after", so it owns its units through
     * the day and s. 40(3.4)(b)(i)'s 30 days without them don't begin at it. The trust sells 100 at a $500 loss on
     * March 1 and buys 100 back on March 10 (the loss suspended); its s. 104(4) day is June 10, the 100 deemed disposed
     * of at their $500 cost; it sells them on September 1. The loss is the trust's on September 1, not on June 10.
     */
    @Test
    void aTrustsDeemedDispositionLeavesItsUnitsHeld() {
        var response = calculate(household()
                .holdings(List.of(holding("family-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "family-n", 100, "500", "1000"),
                        buy("2026-03-10", "family-n", 100),
                        sale("2026-06-10", "family-n", 100, "500", "500")
                                .atDeath(true)
                                .build(),
                        sell("2026-09-01", "family-n", 100, "500", "500")))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(money("500"));
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-09-01", FAMILY, "500"));
    }

    /**
     * A trust's loss is suspended as a corporation's (s. 40(3.3)(a)), and realized on its T3 Schedule 1: bonds sold at
     * a $400 loss and bought back, sold out the next year, the loss realized in that year.
     */
    @Test
    void aTrustsLossIsSuspendedAndRealizedOnItsScheduleOne() {
        var response = calculate(household()
                .properties(List.of(
                        Property.builder().security(X).type(Property.Type.BOND).build()))
                .holdings(List.of(holding("family-n", "2026-10-31", 10)))
                .trades(List.of(
                        sell("2026-11-01", "family-n", 10, "600", "1000"),
                        buy("2026-11-10", "family-n", 10),
                        sell("2027-02-01", "family-n", 10, "650", "600")))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(money("400"));
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2027-02-01", FAMILY, "400"));
        assertThat(response.t3Schedule1())
                .containsExactly(
                        T3Schedule1.builder()
                                .trustId(FAMILY)
                                .year(Year.of(2026))
                                .taxYearEnd(day("2026-12-31"))
                                .suspendedLossesRealized(Money.ZERO)
                                .sharesProceeds(Money.ZERO)
                                .sharesGainOrLoss(Money.ZERO)
                                .bondsProceeds(money("600"))
                                .bondsGainOrLoss(Money.ZERO)
                                .build(),
                        T3Schedule1.builder()
                                .trustId(FAMILY)
                                .year(Year.of(2027))
                                .taxYearEnd(day("2027-12-31"))
                                .suspendedLossesRealized(money("400"))
                                .sharesProceeds(Money.ZERO)
                                .sharesGainOrLoss(Money.ZERO)
                                .bondsProceeds(money("650"))
                                .bondsGainOrLoss(money("-350"))
                                .build());
        assertThat(response.schedule6()).isEmpty();
    }

    // (b)(v)(B), s. 88(1)(e.2), 87(2)(g.3): windings-up

    /** OpCo holds 100, sells them for $800 (cost $1,000) on March 1 and buys 100 back on March 10. */
    private static CapitalPropertyRequest.CapitalPropertyRequestBuilder opcoSoldAndBoughtBack(
            CapitalPropertyRequest.Trade... extra) {
        return household()
                .holdings(List.of(holding("opco-n", "2026-02-28", 100)))
                .trades(Stream.concat(
                                Stream.of(
                                        sell("2026-03-01", "opco-n", 100, "800", "1000"),
                                        buy("2026-03-10", "opco-n", 100)),
                                Arrays.stream(extra))
                        .toList());
    }

    /** (v)(B): a winding-up other than one s. 88(1) applies to realizes the loss as it begins. */
    @Test
    void aWindingUpRealizesTheLossAsItBegins() {
        var response = calculate(opcoSoldAndBoughtBack()
                .windingUps(List.of(windingUp("opco", "2026-06-30").build()))
                .build());

        assertThat(response.suspendedLosses().getFirst().transferorId()).isEqualTo(OPCO);
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-30", OPCO, "200"));
    }

    /**
     * (b): "the first time, after the disposition, ... at which the winding-up ... begins". OpCo's winding-up began on
     * February 1, before it sold on March 1: no (v)(B) time comes after the disposition, and the loss stays suspended
     * until a time of (i), OpCo selling out on August 1. A winding-up beginning on the disposition's own day, after
     * its trades, does realize it.
     */
    @Test
    void aWindingUpBegunBeforeTheDispositionRealizesNothing() {
        var begunBefore = List.of(windingUp("opco", "2026-02-01").build());
        assertThat(calculate(opcoSoldAndBoughtBack().windingUps(begunBefore).build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .isEmpty();
        assertThat(calculate(opcoSoldAndBoughtBack(sell("2026-08-01", "opco-n", 100, "800", "800"))
                                .windingUps(begunBefore)
                                .build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .containsExactly(realization("2026-08-01", OPCO, "200"));

        var sameDay = household()
                .holdings(List.of(holding("opco-n", "2026-01-31", 100)))
                .trades(List.of(buy("2026-02-20", "opco-n", 100), sell("2026-03-01", "opco-n", 100, "800", "1000")))
                .windingUps(List.of(windingUp("opco", "2026-03-01").build()));
        assertThat(calculate(sameDay.build()).suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-03-01", OPCO, "200"));
    }

    /**
     * s. 88(1)(e.2), 87(2)(g.3): OpCo wound up into HoldCo, which holds all its shares, is continued by it: the loss
     * isn't realized at the winding-up; OpCo's account is HoldCo's from then, and when HoldCo sells the units on
     * October 1 the loss is HoldCo's, on its Schedule 6 with the sale.
     */
    @Test
    void aSubsidiaryWoundUpIntoItsParentPassesItsLossOn() {
        var response = calculate(opcoSoldAndBoughtBack(sell("2026-10-01", "opco-n", 100, "900", "800"))
                .windingUps(List.of(windingUp("opco", "2026-06-30")
                        .shareClasses(List.of(shareClass("common", 100)))
                        .shareholders(List.of(shares("holdco", "common", 100)))
                        .build()))
                .build());

        assertThat(response.suspendedLosses().getFirst().transferorId()).isEqualTo(HOLDCO);
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-10-01", HOLDCO, "200"));
        assertThat(response.dispositions().get(1).ownerId()).isEqualTo(HOLDCO);
        assertThat(response.schedule6())
                .extracting(Schedule6::corporationId, Schedule6::capitalGainsOrLosses)
                .containsExactly(tuple(OPCO, Money.ZERO), tuple(HOLDCO, money("-100")));
    }

    /**
     * s. 88(1): "not less than 90% of the issued shares of each class" owned by the parent, every other share by
     * persons it deals with at arm's length. With 90% and Sam's 10% at arm's length it applies; with 89%, or 90% of
     * one class and 80% of another, or Sam not at arm's length, it doesn't, and (v)(B) realizes the loss on June 30.
     */
    @Test
    void aParentHoldsNinetyPercentOfEachClassWithTheRestAtArmsLength() {
        var ninety = windingUp("opco", "2026-06-30")
                .shareClasses(List.of(shareClass("common", 100)))
                .shareholders(List.of(shares("holdco", "common", 90), shares("sam", "common", 10)));
        assertThat(realizedAtTheWindingUp(ninety.build())).isFalse();

        assertThat(realizedAtTheWindingUp(windingUp("opco", "2026-06-30")
                        .shareClasses(List.of(shareClass("common", 100)))
                        .shareholders(List.of(shares("holdco", "common", 89)))
                        .build()))
                .isTrue();
        assertThat(realizedAtTheWindingUp(windingUp("opco", "2026-06-30")
                        .shareClasses(List.of(shareClass("common", 100), shareClass("preferred", 100)))
                        .shareholders(List.of(shares("holdco", "common", 90), shares("holdco", "preferred", 80)))
                        .build()))
                .isTrue();
        assertThat(realizedAtTheWindingUp(
                        ninety.notAtArmsLength(List.of(CapitalPropertyRequest.NotAtArmsLength.builder()
                                        .corporationId(HOLDCO)
                                        .personIds(List.of(PartyId.of("sam")))
                                        .build()))
                                .build()))
                .isTrue();
        // No holders given: no parent.
        assertThat(realizedAtTheWindingUp(windingUp("opco", "2026-06-30")
                        .shareClasses(List.of(shareClass("common", 100)))
                        .build()))
                .isTrue();
    }

    private boolean realizedAtTheWindingUp(WindingUp windingUp) {
        var realizations = calculate(
                        opcoSoldAndBoughtBack().windingUps(List.of(windingUp)).build())
                .suspendedLosses()
                .getFirst()
                .realizations();
        if (realizations.isEmpty()) {
            return false;
        }
        assertThat(realizations).containsExactly(realization("2026-06-30", OPCO, "200"));
        return true;
    }

    /**
     * Arm's length is mutual (s. 251(1): persons "deal with each other"): HoldCo holds 95% and OpCo's sister
     * corporation 5%, the request saying only that the sister doesn't deal at arm's length with HoldCo: s. 88(1)
     * doesn't apply.
     */
    @Test
    void notAtArmsLengthReadsBothWays() {
        var response = calculate(CapitalPropertyRequest.builder()
                .corporations(List.of(corporation("holdco"), corporation("opco"), corporation("sisterco")))
                .accounts(List.of(account("opco-n", "opco")))
                .holdings(List.of(holding("opco-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "opco-n", 100, "800", "1000"), buy("2026-03-10", "opco-n", 100)))
                .windingUps(List.of(windingUp("opco", "2026-06-30")
                        .shareClasses(List.of(shareClass("common", 100)))
                        .shareholders(List.of(shares("holdco", "common", 95), shares("sisterco", "common", 5)))
                        .notAtArmsLength(List.of(CapitalPropertyRequest.NotAtArmsLength.builder()
                                .corporationId(CorporationId.of("sisterco"))
                                .personIds(List.of(PartyId.of("holdco")))
                                .build()))
                        .build()))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-30", OPCO, "200"));
    }

    // Losses carried in, and the states a later request opens from

    private static CapitalPropertyRequest.SuspendedLoss.SuspendedLossBuilder carriedIn(String loss) {
        return CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(PartyId.of("holdco"))
                .security(X)
                .disposedOn(day("2025-11-01"))
                .loss(money(loss));
    }

    /**
     * A loss suspended before the first trade, its units not given, is realized whole once none of what was held
     * before the first trade is held: HoldCo sells 60 of its 100 on March 1 (nothing realized) and the rest on April
     * 1, the loss realized then.
     */
    @Test
    void aLossCarriedInWithoutItsUnitsIsRealizedWhole() {
        var response = calculate(household()
                .suspendedLosses(List.of(carriedIn("400").build()))
                .holdings(List.of(holding("holdco-n", "2025-12-31", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 60, "600", "600"),
                        sell("2026-04-01", "holdco-n", 40, "400", "400")))
                .build());

        assertThat(response.suspendedLosses())
                .containsExactly(SuspendedLoss.builder()
                        .transferorId(HOLDCO)
                        .security(X)
                        .type(Property.Type.SHARE)
                        .disposedOn(day("2025-11-01"))
                        .loss(money("400"))
                        .realizations(List.of(realization("2026-04-01", HOLDCO, "400")))
                        .states(List.of())
                        .affiliatedOwners(List.of())
                        .build());
        assertThat(response.schedule6().getFirst().suspendedLossesRealized()).isEqualTo(money("400"));
        assertThat(response.schedule6().getFirst().capitalGainsOrLosses()).isEqualTo(money("-400"));
    }

    /**
     * What was held before the first trade is an account's first statement, dated before it: a statement after the
     * first trade (here another security's purchase) says only what is held then, so nothing is known to have been
     * held when the loss was suspended and it is realized at its first period.
     */
    @Test
    void onlyAnOpeningStatementIsWhatWasHeldBeforeTheFirstTrade() {
        var response = calculate(household()
                .suspendedLosses(List.of(carriedIn("400").build()))
                .trades(List.of(CapitalPropertyRequest.Acquisition.builder()
                        .date(day("2026-01-05"))
                        .accountId(AccountId.of("sam-n"))
                        .security("Z")
                        .units(BigDecimal.ONE)
                        .build()))
                .holdings(List.of(holding("holdco-n", "2026-01-06", 100)))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2025-12-01", HOLDCO, "400"));
    }

    /** With its units given, each is realized as it goes: 60 of 100 on March 1, $240, the other 40 on April 1. */
    @Test
    void aLossCarriedInWithItsUnitsIsRealizedUnitByUnit() {
        var response = calculate(household()
                .suspendedLosses(
                        List.of(carriedIn("400").units(BigDecimal.valueOf(100)).build()))
                .holdings(List.of(holding("holdco-n", "2025-12-31", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 60, "600", "600"),
                        sell("2026-04-01", "holdco-n", 40, "400", "400")))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-03-01", HOLDCO, "240"), realization("2026-04-01", HOLDCO, "160"));
    }

    /** With nothing held and no trades, a loss carried in is realized at the first period: the day it could begin. */
    @Test
    void aLossCarriedInWithNothingHeldIsRealizedAtItsFirstPeriod() {
        var response = calculate(
                household().suspendedLosses(List.of(carriedIn("400").build())).build());

        // The disposition's own period ends December 1, 2025: the first period begins December 2.
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2025-12-01", HOLDCO, "400"));
    }

    /**
     * The state at the end of a day asked: what is unrealized and what the transferor and its affiliates own that may
     * keep it so, as a later request takes it; and the affiliated owners other than the transferor. A request opened
     * from the state, with the holdings then and the trades since, realizes the loss as the whole history does.
     */
    @Test
    void aRequestOpenedFromAStateAnswersAsTheWholeHistoryDoes() {
        var whole = calculate(household()
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        buy("2026-03-10", "alex-n", 100),
                        sell("2026-09-01", "alex-n", 100, "500", "500")))
                .statesOn(List.of(day("2026-02-28"), day("2026-04-30"), day("2026-09-30")))
                .affiliatedOwnersOn(List.of(day("2026-05-31")))
                .build());

        var loss = whole.suspendedLosses().getFirst();
        assertThat(loss.realizations()).containsExactly(realization("2026-09-01", HOLDCO, "500"));
        var state = CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(HOLDCO)
                .security(X)
                .disposedOn(day("2026-03-01"))
                .loss(money("500"))
                .units(new BigDecimal("100"))
                .unrealized(Unrealized.builder()
                        .through(day("2026-04-30"))
                        .loss(money("500"))
                        .units(new BigDecimal("100"))
                        .ownedProperties(List.of(Owned.builder()
                                .accountId(AccountId.of("alex-n"))
                                .acquiredOn(day("2026-03-10"))
                                .units(new BigDecimal("100"))
                                .substituted(true)
                                .build()))
                        .build())
                .build();
        // No state before the disposition, nor once it is all realized.
        assertThat(loss.states()).hasSize(1);
        assertThat(loss.states().getFirst().getTransferorId()).isEqualTo(HOLDCO);
        assertThat(loss.states().getFirst().getLoss()).isEqualTo(money("500"));
        assertThat(loss.states().getFirst().findUnits().orElseThrow()).isEqualByComparingTo("100");
        var unrealized = loss.states().getFirst().findUnrealized().orElseThrow();
        assertThat(unrealized.getThrough()).isEqualTo(day("2026-04-30"));
        assertThat(unrealized.getLoss()).isEqualTo(money("500"));
        assertThat(unrealized.getUnits()).isEqualByComparingTo("100");
        assertThat(unrealized.getOwnedProperties()).singleElement().satisfies(owned -> {
            assertThat(owned.getAccountId()).isEqualTo(AccountId.of("alex-n"));
            assertThat(owned.getAcquiredOn()).isEqualTo(day("2026-03-10"));
            assertThat(owned.getUnits()).isEqualByComparingTo("100");
            assertThat(owned.isSubstituted()).isTrue();
        });
        assertThat(loss.affiliatedOwners())
                .containsExactly(
                        AffiliatedOwners.builder()
                                .through(day("2026-04-30"))
                                .ownerIds(List.of(ALEX))
                                .unrealized(money("500"))
                                .build(),
                        AffiliatedOwners.builder()
                                .through(day("2026-05-31"))
                                .ownerIds(List.of(ALEX))
                                .unrealized(money("500"))
                                .build());

        var opened = calculate(household()
                .affiliations(List.of(alexControlsHoldco(2026)))
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-04-30"))
                .holdings(List.of(holding("alex-n", "2026-04-30", 100)))
                .trades(List.of(sell("2026-09-01", "alex-n", 100, "500", "500")))
                .build());
        assertThat(opened.suspendedLosses().getFirst().realizations()).isEqualTo(loss.realizations());
        assertThat(opened.suspendedLosses().getFirst().loss()).isEqualTo(money("500"));
    }

    /**
     * A state lists every acquisition of the 30 days before it as identical property (a period can begin as it ages
     * out), and what is left after a part is realized. HoldCo sells 100 at a $500 loss and buys 100 back; sells 40 on
     * June 1 and buys 5 on June 20. In the period beginning June 1 the 60 still held and the 5 bought on the 20th are
     * owned, so 35 units' $175 is realized on June 1; the 5 are identical property until July 21, when they were
     * acquired on the day 31 days before, so $25 more is realized on July 20. The state on June 30: $325 on 65 units,
     * the substituted property 60 by its account's lowest balance since, and the 5 units of June 20.
     */
    @Test
    void aStateGivesWhatIsLeftAndTheRecentAcquisitions() {
        var whole = calculate(soldAndBoughtBack(
                        sell("2026-06-01", "holdco-n", 40, "200", "200"),
                        buy("2026-06-20", "holdco-n", 5),
                        sell("2026-11-02", "holdco-n", 65, "325", "325"))
                .statesOn(List.of(day("2026-06-30")))
                .build());

        var loss = whole.suspendedLosses().getFirst();
        assertThat(loss.realizations())
                .containsExactly(
                        realization("2026-06-01", HOLDCO, "175"),
                        realization("2026-07-20", HOLDCO, "25"),
                        realization("2026-11-02", HOLDCO, "300"));
        var state = loss.states().getFirst();
        var unrealized = state.findUnrealized().orElseThrow();
        assertThat(unrealized.getLoss()).isEqualTo(money("325"));
        assertThat(unrealized.getUnits()).isEqualByComparingTo("65");
        assertThat(unrealized.getOwnedProperties())
                .extracting(Owned::getAcquiredOn, o -> o.getUnits().intValueExact(), Owned::isSubstituted)
                .containsExactly(tuple(day("2026-03-10"), 60, true), tuple(day("2026-06-20"), 5, false));
        // The transferor itself owns them: no other affiliated owner.
        assertThat(loss.affiliatedOwners().getFirst().ownerIds()).isEmpty();
        assertThat(loss.affiliatedOwners().getFirst().unrealized()).isEqualTo(money("325"));

        var opened = calculate(household()
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-06-30"))
                .holdings(List.of(holding("holdco-n", "2026-06-30", 65)))
                .trades(List.of(sell("2026-11-02", "holdco-n", 65, "325", "325")))
                .build());
        assertThat(opened.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-07-20", HOLDCO, "25"), realization("2026-11-02", HOLDCO, "300"));
    }

    /**
     * Opened from a state, an acquisition it lists as identical property counts until it ages: HoldCo sold out on
     * September 1 but for 10 units bought on September 20, which keep $50 suspended; opened from the state on
     * September 30 (the substituted property, all gone long before, no longer listed), with no trades since, the $50
     * is realized on October 20, as the whole history has it.
     */
    @Test
    void identicalPropertyCarriedInAStateAgesOut() {
        var whole = calculate(
                soldAndBoughtBack(sell("2026-09-01", "holdco-n", 100, "500", "500"), buy("2026-09-20", "holdco-n", 10))
                        .statesOn(List.of(day("2026-09-30")))
                        .build());
        var state = whole.suspendedLosses().getFirst().states().getFirst();
        assertThat(state.findUnrealized().orElseThrow().getLoss()).isEqualTo(money("50"));
        assertThat(state.findUnrealized().orElseThrow().getOwnedProperties())
                .extracting(Owned::getAcquiredOn, o -> o.getUnits().intValueExact(), Owned::isSubstituted)
                .containsExactly(tuple(day("2026-09-20"), 10, false));

        var opened = calculate(household()
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-09-30"))
                .holdings(List.of(holding("holdco-n", "2026-09-30", 10)))
                .build());
        assertThat(opened.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-10-20", HOLDCO, "50"));
    }

    // thirtyDayPeriodsEndingBy: only a period ending by the last day the trades are known to is tested

    /**
     * Sold out on September 1, the period runs through September 30: with the trades known to September 29 it isn't
     * tested (a purchase on the 30th would keep the loss suspended), and nothing is realized; known to September 30,
     * the loss is realized on September 1.
     */
    @Test
    void onlyAPeriodEndingByTheLastDayKnownIsTested() {
        var soldOut = soldAndBoughtBack(sell("2026-09-01", "holdco-n", 100, "500", "500"));

        assertThat(calculate(soldOut.thirtyDayPeriodsEndingBy(day("2026-09-29")).build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .isEmpty();
        assertThat(calculate(soldOut.thirtyDayPeriodsEndingBy(day("2026-09-30")).build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .containsExactly(realization("2026-09-01", HOLDCO, "500"));
        // Known only to a day before the period begins: nothing of it is tested.
        assertThat(calculate(soldOut.thirtyDayPeriodsEndingBy(day("2026-08-31")).build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .isEmpty();
    }

    /**
     * A winding-up after the last day known realizes nothing yet (which time is the first isn't known); one on or
     * before it realizes what is known to reach it: the units covered in every period begun before it.
     */
    @Test
    void aWindingUpIsReadOnlyToTheLastDayKnown() {
        var woundUp = opcoSoldAndBoughtBack()
                .windingUps(List.of(windingUp("opco", "2026-06-30").build()));

        assertThat(calculate(woundUp.thirtyDayPeriodsEndingBy(day("2026-06-29")).build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .isEmpty();
        assertThat(calculate(woundUp.thirtyDayPeriodsEndingBy(day("2026-06-30")).build())
                        .suspendedLosses()
                        .getFirst()
                        .realizations())
                .containsExactly(realization("2026-06-30", OPCO, "200"));
    }

    /**
     * OpCo sells 30 of the 100 units bought back on June 20 and is wound up on June 30, the trades known to July 5.
     * The period beginning June 20 ends July 19, past the last day known: the 30 units gone may have been realized
     * on June 20 or, were they bought back by July 19, only at the winding-up, so their time isn't known; the 70
     * still held are covered in every period begun before the winding-up, and their $140 is realized as it begins.
     */
    @Test
    void unitsCoveredInEveryPeriodBeforeAWindingUpAreRealizedAtIt() {
        var response = calculate(opcoSoldAndBoughtBack(sell("2026-06-20", "opco-n", 30, "240", "240"))
                .windingUps(List.of(windingUp("opco", "2026-06-30").build()))
                .thirtyDayPeriodsEndingBy(day("2026-07-05"))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-30", OPCO, "140"));
    }

    /**
     * Two periods begun before the winding-up end past the last day known, and a purchase between them keeps
     * everything known covered: OpCo sells 30 of the 100 on June 20 and 20 more on June 25, buys 5 on June 27 and is
     * wound up on June 30, the trades known to July 5. In the period begun June 20, 70 units are owned at its start;
     * in the one begun June 25, 50, and 5 more from June 27 (identical property acquired in the 31 days before): 55
     * units are covered at some time in every period, and their $110 is realized as the winding-up begins.
     */
    @Test
    void theUnitsKnownCoveredAreTheFewestOfThePeriodsBegun() {
        var response = calculate(opcoSoldAndBoughtBack(
                        sell("2026-06-20", "opco-n", 30, "240", "240"),
                        sell("2026-06-25", "opco-n", 20, "160", "160"),
                        buy("2026-06-27", "opco-n", 5))
                .windingUps(List.of(windingUp("opco", "2026-06-30").build()))
                .thirtyDayPeriodsEndingBy(day("2026-07-05"))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-30", OPCO, "110"));
    }

    /**
     * A cent's loss on 100 units, the same way: 30 units known to reach the winding-up carry 0.3 of a cent, nil at the
     * cent, so nothing is realized at it; 60 carry 0.6 of a cent, the cent, and with it all that is left.
     */
    @Test
    void theUnitsReachingAWindingUpRealizeTheirShareAtTheCent() {
        assertThat(aCentsLossWithUnitsSoldBeforeTheWindingUp(70)).isEmpty();
        assertThat(aCentsLossWithUnitsSoldBeforeTheWindingUp(40))
                .containsExactly(realization("2026-06-30", OPCO, "0.01"));
    }

    private static List<Realization> aCentsLossWithUnitsSoldBeforeTheWindingUp(int sold) {
        return calculate(household()
                        .holdings(List.of(holding("opco-n", "2026-02-28", 100)))
                        .trades(List.of(
                                sell("2026-03-01", "opco-n", 100, "999.99", "1000"),
                                buy("2026-03-10", "opco-n", 100),
                                sell("2026-06-20", "opco-n", sold, "1", "1")))
                        .windingUps(List.of(windingUp("opco", "2026-06-30").build()))
                        .thirtyDayPeriodsEndingBy(day("2026-07-05"))
                        .build())
                .suspendedLosses()
                .getFirst()
                .realizations();
    }

    /**
     * The states asked through a loss's life: none before its disposition; on March 5, before the units are bought
     * back, nothing is owned yet; on March 31 the units of March 10 are the substituted property, listed once; on
     * June 10, while they are held, the same. From 2027 Alex controls nothing, so the loss is HoldCo's on December 31,
     * 2026: a day asked from then on has no state, none of it being unrealized.
     */
    @Test
    void statesThroughALossesLife() {
        var response = calculate(household()
                .affiliations(List.of(
                        alexControlsHoldco(2026),
                        year(2027)
                                .corporations(List.of(held("holdco", Map.of("alex", 50))))
                                .build()))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "holdco-n", 100, "500", "1000"), buy("2026-03-10", "alex-n", 100)))
                .statesOn(List.of(day("2026-03-05"), day("2026-03-31"), day("2026-06-10")))
                .affiliatedOwnersOn(List.of(day("2026-12-30"), day("2026-12-31"), day("2027-06-30")))
                .build());

        var loss = response.suspendedLosses().getFirst();
        assertThat(loss.realizations()).containsExactly(realization("2026-12-31", HOLDCO, "500"));
        assertThat(loss.states())
                .extracting(
                        state -> state.findUnrealized().orElseThrow().getThrough(),
                        state -> state.findUnrealized()
                                .orElseThrow()
                                .getOwnedProperties()
                                .size())
                .containsExactly(tuple(day("2026-03-05"), 0), tuple(day("2026-03-31"), 1), tuple(day("2026-06-10"), 1));
        assertThat(loss.affiliatedOwners())
                .extracting(AffiliatedOwners::through, AffiliatedOwners::ownerIds)
                .containsExactly(
                        tuple(day("2026-03-05"), List.of()),
                        tuple(day("2026-03-31"), List.of(ALEX)),
                        tuple(day("2026-06-10"), List.of(ALEX)),
                        tuple(day("2026-12-30"), List.of(ALEX)));
    }

    /** While the loss stays suspended, a state is given however long after the last trade. */
    @Test
    void aStateLongAfterTheLastTrade() {
        var response = calculate(
                soldAndBoughtBack().statesOn(List.of(day("2030-01-01"))).build());

        var state = response.suspendedLosses().getFirst().states().getFirst();
        assertThat(state.findUnrealized().orElseThrow().getThrough()).isEqualTo(day("2030-01-01"));
        assertThat(state.findUnrealized().orElseThrow().getLoss()).isEqualTo(money("500"));
        assertThat(response.suspendedLosses()
                        .getFirst()
                        .affiliatedOwners()
                        .getFirst()
                        .ownerIds())
                .isEmpty();
    }

    /**
     * Identical property an affiliated person acquired exactly 30 days before a state's day was acquired on the day
     * 31 days before a period beginning the next day, not after it: it is listed, but its owner keeps nothing
     * suspended. HoldCo sells 90 of the 100 on September 1 and Alex, who controls it, buys 10 on September 20: 20
     * units stay covered and 80 units' $400 is realized on September 1; Alex's 10 age on October 21, $50 more realized
     * on October 20, the last $50 on HoldCo's own 10. On October 19 Alex is an affiliated owner; on October 20, with
     * $50 left, no longer.
     */
    @Test
    void identicalPropertyThirtyDaysOldNoLongerMakesItsOwnerOne() {
        var response = calculate(
                soldAndBoughtBack(sell("2026-09-01", "holdco-n", 90, "450", "450"), buy("2026-09-20", "alex-n", 10))
                        .affiliations(List.of(alexControlsHoldco(2026)))
                        .affiliatedOwnersOn(List.of(day("2026-10-19"), day("2026-10-20")))
                        .build());

        var loss = response.suspendedLosses().getFirst();
        assertThat(loss.realizations())
                .containsExactly(realization("2026-09-01", HOLDCO, "400"), realization("2026-10-20", HOLDCO, "50"));
        assertThat(loss.states()).isEmpty();
        assertThat(loss.affiliatedOwners())
                .extracting(AffiliatedOwners::through, AffiliatedOwners::ownerIds, AffiliatedOwners::unrealized)
                .containsExactly(
                        tuple(day("2026-10-19"), List.of(ALEX), money("100")),
                        tuple(day("2026-10-20"), List.of(), money("50")));
    }

    /**
     * An owner is an affiliated one by the next day's facts: HoldCo buys back 50 of the 100 units and Alex, who
     * controls it in 2026 and not in 2027, the other 50. At 2027's first instant his 50 are no affiliated person's:
     * $250 is HoldCo's on December 31, 2026, and at that day's end he is no affiliated owner of what is left.
     */
    @Test
    void anOwnerNotAffiliatedTheNextDayIsNotAnAffiliatedOwner() {
        var response = calculate(household()
                .affiliations(List.of(
                        alexControlsHoldco(2026),
                        year(2027)
                                .corporations(List.of(held("holdco", Map.of("alex", 50))))
                                .build()))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        buy("2026-03-10", "holdco-n", 50),
                        buy("2026-03-12", "alex-n", 50)))
                .affiliatedOwnersOn(List.of(day("2026-12-30"), day("2026-12-31")))
                .build());

        var loss = response.suspendedLosses().getFirst();
        assertThat(loss.realizations()).containsExactly(realization("2026-12-31", HOLDCO, "250"));
        assertThat(loss.affiliatedOwners())
                .extracting(AffiliatedOwners::through, AffiliatedOwners::ownerIds, AffiliatedOwners::unrealized)
                .containsExactly(
                        tuple(day("2026-12-30"), List.of(ALEX), money("500")),
                        tuple(day("2026-12-31"), List.of(), money("250")));
    }

    /**
     * Opened from a state, the states asked again: none on or before the day it was worked out to; identical property
     * carried in the state is listed while within 30 days, then not, the loss still suspended on the substituted
     * property. The whole history's answer of June 30 opens the request; the 5 units of June 20 are listed on July 10
     * and gone from the list on August 15 (their $25 realized on July 20).
     */
    @Test
    void statesOfARequestOpenedFromAState() {
        var whole = calculate(
                soldAndBoughtBack(sell("2026-06-01", "holdco-n", 40, "200", "200"), buy("2026-06-20", "holdco-n", 5))
                        .statesOn(List.of(day("2026-06-30")))
                        .build());
        var state = whole.suspendedLosses().getFirst().states().getFirst();

        var opened = calculate(household()
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-06-30"))
                .holdings(List.of(holding("holdco-n", "2026-06-30", 65)))
                .statesOn(List.of(day("2026-06-30"), day("2026-07-10"), day("2026-08-15")))
                .build());

        var loss = opened.suspendedLosses().getFirst();
        assertThat(loss.realizations()).containsExactly(realization("2026-07-20", HOLDCO, "25"));
        assertThat(loss.states())
                .extracting(
                        s -> s.findUnrealized().orElseThrow().getThrough(),
                        s -> s.findUnrealized().orElseThrow().getLoss(),
                        s -> s.findUnrealized().orElseThrow().getOwnedProperties().stream()
                                .map(Owned::getAcquiredOn)
                                .toList())
                .containsExactly(
                        tuple(day("2026-07-10"), money("325"), List.of(day("2026-03-10"), day("2026-06-20"))),
                        tuple(day("2026-08-15"), money("300"), List.of(day("2026-03-10"))));
    }

    /**
     * Opened from a state, with a purchase by someone affiliated with no one (Sam, October 10) and a death on December
     * 31 among the people: the 10 units of September 20 carried in the state still count for a period beginning
     * October 10, and the $50 is realized on October 20, as the whole history has it.
     */
    @Test
    void identicalPropertyCarriedInAStateCountsUntilItAges() {
        var whole = calculate(
                soldAndBoughtBack(sell("2026-09-01", "holdco-n", 100, "500", "500"), buy("2026-09-20", "holdco-n", 10))
                        .statesOn(List.of(day("2026-09-30")))
                        .build());
        var state = whole.suspendedLosses().getFirst().states().getFirst();

        var opened = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("sam"), person("kit", "2026-12-31"), person("jo", "2025-06-30")))
                .corporations(List.of(corporation("holdco")))
                .accounts(List.of(account("sam-n", "sam"), account("holdco-n", "holdco")))
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-09-30"))
                .holdings(List.of(holding("holdco-n", "2026-09-30", 10)))
                .trades(List.of(buy("2026-10-10", "sam-n", 10)))
                .build());

        assertThat(opened.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-10-20", HOLDCO, "50"));
    }

    /**
     * Units bought in the 30 days before the sale, on its day after it, and after it are the substituted property
     * alike: OpCo buys 60 on February 10, sells 100 at a $200 loss on March 1 and buys 20 that day and 20 on March 10,
     * holding 100 at the period's end; the loss is suspended until it sells out on August 1.
     */
    @Test
    void unitsBoughtBeforeTheSaleAndOnItsDayAreTheSubstitutedProperty() {
        var response = calculate(household()
                .holdings(List.of(holding("opco-n", "2026-01-31", 100)))
                .trades(List.of(
                        buy("2026-02-10", "opco-n", 60),
                        sell("2026-03-01", "opco-n", 100, "800", "1000"),
                        buy("2026-03-01", "opco-n", 20),
                        buy("2026-03-10", "opco-n", 20),
                        sell("2026-08-01", "opco-n", 100, "800", "800")))
                .statesOn(List.of(day("2026-04-30")))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(money("200"));
        var loss = response.suspendedLosses().getFirst();
        assertThat(loss.realizations()).containsExactly(realization("2026-08-01", OPCO, "200"));
        var state = loss.states().getFirst();
        assertThat(state.findUnrealized().orElseThrow().getOwnedProperties())
                .extracting(Owned::getAcquiredOn, o -> o.getUnits().intValueExact(), Owned::isSubstituted)
                .containsExactly(
                        tuple(day("2026-02-10"), 60, true),
                        tuple(day("2026-03-01"), 20, true),
                        tuple(day("2026-03-10"), 20, true));

        // Opened from the state, the same: none of the acquisitions ages into a period of its own.
        var opened = calculate(household()
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-04-30"))
                .holdings(List.of(holding("opco-n", "2026-04-30", 100)))
                .trades(List.of(sell("2026-08-01", "opco-n", 100, "800", "800")))
                .build());
        assertThat(opened.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-08-01", OPCO, "200"));
    }

    /**
     * A death inside a period: Alex, who controls HoldCo, holds the 100 units it sold at a $500 loss. He sells 50 on
     * June 1 and dies on June 10, his account passing to Sam, affiliated with no one. In the period beginning June 1
     * the other 50 are his to his death, so only 50 units' $250 is realized on June 1; from the day after his death no
     * affiliated person owns any, and the rest is HoldCo's on June 10.
     */
    @Test
    void aDeathInsideAPeriodEndsWhatTheDeceasedCovered() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-10"), person("sam")))
                .corporations(List.of(corporation("holdco")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("alex-n"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .build(),
                        account("holdco-n", "holdco")))
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        buy("2026-03-10", "alex-n", 100),
                        sell("2026-06-01", "alex-n", 50, "250", "250"),
                        sale("2026-06-10", "alex-n", 50, "250", "250")
                                .atDeath(true)
                                .build()))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-01", HOLDCO, "250"), realization("2026-06-10", HOLDCO, "250"));
        assertThat(response.dispositions().get(2).ownerId()).isEqualTo(ALEX);
    }

    /**
     * s. 104(4) reacquisition guard applies to an account that passed to a trust at its original owner's death: Alex's
     * account passes to the spousal trust on June 10, 2026; the trust later suffers a s. 104(4) deemed disposition
     * (atDeath) on September 1, 2026 when the surviving spouse dies. Because the trust immediately reacquires the
     * property, HoldCo's suspended loss on those units is not realized.
     */
    @Test
    void aTrustsDeemedDispositionOnAnAccountPassedAtDeathKeepsUnitsHeld() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-10"), person("sam")))
                .corporations(List.of(corporation("holdco")))
                .trusts(List.of(CapitalPropertyTestUtils.trust("family")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("alex-n"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtDeathById(PartyId.of("family"))
                                .build(),
                        account("holdco-n", "holdco")))
                .affiliations(List.of(year(2026)
                        .corporations(List.of(held("holdco", Map.of("sam", 100))))
                        .spouses(List.of(spouses("alex", "sam")))
                        .trusts(List.of(CapitalPropertyTestUtils.beneficiaries("family")
                                .majorityInterestBeneficiaryIds(List.of(PartyId.of("sam")))
                                .build()))
                        .build()))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        buy("2026-03-10", "alex-n", 100),
                        sale("2026-06-10", "alex-n", 100, "500", "500")
                                .atDeath(true)
                                .build(),
                        sale("2026-09-01", "alex-n", 100, "600", "500")
                                .atDeath(true)
                                .build()))
                .build());

        assertThat(response.dispositions().get(2).ownerId()).isEqualTo(FAMILY);
        assertThat(response.suspendedLosses().getFirst().realizations()).isEmpty();
    }

    /**
     * A period that crosses a year's start reads the new year's affiliations from then. HoldCo sells 100 at a $500
     * loss on November 20, 2026, buys them back on November 25 and sells them on December 21. Sam bought 100 on
     * December 1, affiliated with no one in 2026 and Alex's spouse from 2027, he controlling HoldCo: her units aren't
     * the substituted property, but in the period beginning December 21 they are identical property acquired after
     * November 20 that an affiliated person owns from January 1, so nothing is realized on December 21. For the period
     * beginning January 1 they were acquired on the day 31 days before, not after: the loss is HoldCo's on December
     * 31, 2026.
     */
    @Test
    void aPeriodCrossingAYearsStartReadsTheNewYearsAffiliations() {
        var response = calculate(household()
                .affiliations(List.of(
                        alexControlsHoldco(2026),
                        year(2027)
                                .corporations(List.of(held("holdco", Map.of("alex", 51))))
                                .spouses(List.of(spouses("alex", "sam")))
                                .build()))
                .holdings(List.of(holding("holdco-n", "2026-10-31", 100)))
                .trades(List.of(
                        sell("2026-11-20", "holdco-n", 100, "500", "1000"),
                        buy("2026-11-25", "holdco-n", 100),
                        buy("2026-12-01", "sam-n", 100),
                        sell("2026-12-21", "holdco-n", 100, "500", "500")))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-12-31", HOLDCO, "500"));
    }

    /**
     * The year's facts reach past the last trade: Alex controls HoldCo in 2026 and 2027 and no one from 2028, with no
     * trade after 2026; the loss his units keep suspended is HoldCo's on December 31, 2027.
     */
    @Test
    void affiliationEndingYearsAfterTheLastTrade() {
        var response = calculate(household()
                .affiliations(List.of(
                        alexControlsHoldco(2026),
                        year(2028)
                                .corporations(List.of(held("holdco", Map.of("alex", 50))))
                                .build()))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "holdco-n", 100, "500", "1000"), buy("2026-03-10", "alex-n", 100)))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2027-12-31", HOLDCO, "500"));
    }

    /**
     * A purchase on the day of the buyer's death, before it, is an affiliated person's while he lives: HoldCo sells
     * out on June 1; Alex, who controls it, buys 10 on June 10 and dies that day, his account passing to Sam,
     * affiliated with no one. In the period beginning June 1 the 10 are his for part of June 10, so 90 units' $450 is
     * realized on June 1 and the last $50 on June 10, immediately before the period beginning the day after his death.
     */
    @Test
    void aPurchaseOnTheDayOfADeathIsTheBuyersToTheDaysEnd() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-10"), person("sam")))
                .corporations(List.of(corporation("holdco")))
                .accounts(List.of(
                        CapitalPropertyRequest.Account.builder()
                                .id(AccountId.of("alex-n"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtDeathById(PartyId.of("sam"))
                                .build(),
                        account("holdco-n", "holdco")))
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        buy("2026-03-10", "holdco-n", 100),
                        sell("2026-06-01", "holdco-n", 100, "500", "500"),
                        buy("2026-06-10", "alex-n", 10)))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-01", HOLDCO, "450"), realization("2026-06-10", HOLDCO, "50"));
    }

    /**
     * After a winding-up realizes what is known to reach it, the rest stays suspended, its owners still asked: with 55
     * of the 100 units' $110 realized on June 30, $90 is left on July 3. And identical property an affiliated person
     * bought and sold again within 30 days is listed in a state with no units, its holder no affiliated owner.
     */
    @Test
    void whatIsLeftAfterAPartIsRealizedIsStillAsked() {
        var woundUp = calculate(opcoSoldAndBoughtBack(
                        sell("2026-06-20", "opco-n", 30, "240", "240"),
                        sell("2026-06-25", "opco-n", 20, "160", "160"),
                        buy("2026-06-27", "opco-n", 5))
                .windingUps(List.of(windingUp("opco", "2026-06-30").build()))
                .thirtyDayPeriodsEndingBy(day("2026-07-05"))
                .affiliatedOwnersOn(List.of(day("2026-07-03")))
                .build());
        assertThat(woundUp.suspendedLosses().getFirst().affiliatedOwners())
                .extracting(AffiliatedOwners::through, AffiliatedOwners::unrealized)
                .containsExactly(tuple(day("2026-07-03"), money("90")));

        var boughtAndSold = calculate(
                soldAndBoughtBack(buy("2026-09-20", "alex-n", 10), sell("2026-09-25", "alex-n", 10, "50", "50"))
                        .affiliations(List.of(alexControlsHoldco(2026)))
                        .statesOn(List.of(day("2026-10-01")))
                        .build());
        var loss = boughtAndSold.suspendedLosses().getFirst();
        assertThat(loss.states().getFirst().findUnrealized().orElseThrow().getOwnedProperties())
                .extracting(o -> o.getAccountId().value(), o -> o.getUnits().intValueExact(), Owned::isSubstituted)
                .containsExactly(tuple("holdco-n", 100, true), tuple("alex-n", 0, false));
        assertThat(loss.affiliatedOwners().getFirst().ownerIds()).isEmpty();
    }

    /**
     * A request opened from a state may give again the trades of the 30 days before it (a later sale's substitutes):
     * an acquisition the state already lists is read from the state alone. The 5 units of June 20, given again with
     * the holding of June 19, are listed once on July 10.
     */
    @Test
    void tradesBeforeAStatesDayAreReadFromTheStateAlone() {
        var whole = calculate(
                soldAndBoughtBack(sell("2026-06-01", "holdco-n", 40, "200", "200"), buy("2026-06-20", "holdco-n", 5))
                        .statesOn(List.of(day("2026-06-30")))
                        .build());
        var state = whole.suspendedLosses().getFirst().states().getFirst();

        var opened = calculate(household()
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-06-30"))
                .holdings(List.of(holding("holdco-n", "2026-06-19", 60)))
                .trades(List.of(buy("2026-06-20", "holdco-n", 5)))
                .statesOn(List.of(day("2026-07-10")))
                .build());

        var loss = opened.suspendedLosses().getFirst();
        assertThat(loss.realizations()).containsExactly(realization("2026-07-20", HOLDCO, "25"));
        assertThat(loss.states().getFirst().findUnrealized().orElseThrow().getOwnedProperties())
                .extracting(Owned::getAcquiredOn, o -> o.getUnits().intValueExact(), Owned::isSubstituted)
                .containsExactly(tuple(day("2026-03-10"), 60, true), tuple(day("2026-06-20"), 5, false));
    }

    /**
     * A death earlier in the same year before {@code through} ends affiliation for the remainder of that year: with
     * {@code thirtyDayPeriodsEndingBy} set, the carried-in loss must still realize rather than reading pre-death
     * January 1 affiliation.
     */
    @Test
    void deathBeforeThroughInSameYearStillRealizesCarriedInLoss() {
        var state = CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(HOLDCO)
                .security(X)
                .disposedOn(day("2025-11-01"))
                .loss(money("500"))
                .units(new BigDecimal("100"))
                .unrealized(Unrealized.builder()
                        .through(day("2026-06-15"))
                        .loss(money("500"))
                        .units(new BigDecimal("100"))
                        .ownedProperties(List.of(Owned.builder()
                                .accountId(AccountId.of("sam-n"))
                                .acquiredOn(day("2025-11-10"))
                                .units(new BigDecimal("100"))
                                .substituted(true)
                                .build()))
                        .build())
                .build();
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-03-01"), person("sam")))
                .corporations(List.of(corporation("holdco")))
                .accounts(List.of(account("sam-n", "sam"), account("holdco-n", "holdco")))
                .affiliations(List.of(alexControlsHoldco(2026).toBuilder()
                        .spouses(List.of(spouses("alex", "sam")))
                        .build()))
                .suspendedLosses(List.of(state))
                .lossesWorkedOutThrough(day("2026-06-15"))
                .holdings(List.of(holding("sam-n", "2026-06-15", 200)))
                .trades(List.of(sell("2026-06-16", "sam-n", 1, "10", "10")))
                .thirtyDayPeriodsEndingBy(day("2026-08-31"))
                .build());

        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-16", HOLDCO, "500"));
    }

    /**
     * Carried-in and newly suspended losses with {@code thirtyDayPeriodsEndingBy} set: fully covered by one account or
     * across two affiliated accounts (with and without {@code statesOn}), partially covered across accounts, or
     * disposed of after {@code thirtyDayPeriodsEndingBy}.
     */
    @Test
    void boundedEndingByCoversSingleAndMultiAccountSuspensions() {
        // Carried-in: single account covers whole loss, with and without statesOn.
        var singleCarried = CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(HOLDCO)
                .security(X)
                .disposedOn(day("2025-11-01"))
                .loss(money("500"))
                .units(new BigDecimal("100"))
                .unrealized(Unrealized.builder()
                        .through(day("2025-12-31"))
                        .loss(money("500"))
                        .units(new BigDecimal("100"))
                        .ownedProperties(List.of(
                                Owned.builder()
                                        .accountId(AccountId.of("holdco-n"))
                                        .acquiredOn(day("2025-11-10"))
                                        .units(new BigDecimal("100"))
                                        .substituted(true)
                                        .build(),
                                Owned.builder()
                                        .accountId(AccountId.of("sam-n"))
                                        .acquiredOn(day("2025-12-20"))
                                        .units(new BigDecimal("10"))
                                        .substituted(false)
                                        .build()))
                        .build())
                .build();
        var singleResp = calculate(household()
                .suspendedLosses(List.of(singleCarried))
                .lossesWorkedOutThrough(day("2025-12-31"))
                .holdings(List.of(holding("holdco-n", "2025-12-31", 100)))
                .statesOn(List.of(day("2026-06-30")))
                .thirtyDayPeriodsEndingBy(day("2026-12-31"))
                .build());
        assertThat(singleResp.suspendedLosses().getFirst().realizations()).isEmpty();
        assertThat(singleResp.suspendedLosses().getFirst().states()).hasSize(1);

        // Carried-in: two affiliated accounts together cover 100 units (60 + 40), plus an unaffiliated account.
        var multiCarried = CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(HOLDCO)
                .security(X)
                .disposedOn(day("2025-11-01"))
                .loss(money("500"))
                .units(new BigDecimal("100"))
                .unrealized(Unrealized.builder()
                        .through(day("2025-12-31"))
                        .loss(money("500"))
                        .units(new BigDecimal("100"))
                        .ownedProperties(List.of(
                                Owned.builder()
                                        .accountId(AccountId.of("sam-n"))
                                        .acquiredOn(day("2025-11-10"))
                                        .units(new BigDecimal("100"))
                                        .substituted(true)
                                        .build(),
                                Owned.builder()
                                        .accountId(AccountId.of("holdco-n"))
                                        .acquiredOn(day("2025-11-10"))
                                        .units(new BigDecimal("60"))
                                        .substituted(true)
                                        .build(),
                                Owned.builder()
                                        .accountId(AccountId.of("alex-n"))
                                        .acquiredOn(day("2025-11-10"))
                                        .units(new BigDecimal("40"))
                                        .substituted(true)
                                        .build()))
                        .build())
                .build();
        var multiResp = calculate(household()
                .affiliations(List.of(alexControlsHoldco(2026)))
                .suspendedLosses(List.of(multiCarried))
                .lossesWorkedOutThrough(day("2025-12-31"))
                .holdings(List.of(
                        holding("sam-n", "2025-12-31", 100),
                        holding("holdco-n", "2025-12-31", 60),
                        holding("alex-n", "2025-12-31", 40)))
                .thirtyDayPeriodsEndingBy(day("2026-12-31"))
                .build());
        assertThat(multiResp.suspendedLosses().getFirst().realizations()).isEmpty();

        // Newly suspended: two affiliated accounts bought before sale together cover 100 units, with statesOn.
        var newMulti = calculate(household()
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2026-01-31", 100)))
                .trades(List.of(
                        buy("2026-02-15", "holdco-n", 60),
                        buy("2026-02-20", "alex-n", 40),
                        sell("2026-03-01", "holdco-n", 100, "500", "1000")))
                .statesOn(List.of(day("2026-06-30")))
                .thirtyDayPeriodsEndingBy(day("2026-12-31"))
                .build());
        assertThat(newMulti.suspendedLosses().getFirst().realizations()).isEmpty();
        assertThat(newMulti.suspendedLosses().getFirst().states()).hasSize(1);

        // Newly suspended with thirtyDayPeriodsEndingBy before disposition skips realizations.
        var beforeDisposition = calculate(household()
                .holdings(List.of(holding("holdco-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "holdco-n", 100, "500", "1000"), buy("2026-03-10", "holdco-n", 100)))
                .thirtyDayPeriodsEndingBy(day("2026-02-28"))
                .build());
        assertThat(beforeDisposition.suspendedLosses().getFirst().realizations())
                .isEmpty();

        // Newly suspended: single account bought before sale covers whole loss, and partial multi-account falls back.
        var newSingle = calculate(household()
                .holdings(List.of(holding("holdco-n", "2026-01-31", 100)))
                .trades(List.of(buy("2026-02-15", "holdco-n", 100), sell("2026-03-01", "holdco-n", 100, "500", "1000")))
                .thirtyDayPeriodsEndingBy(day("2026-12-31"))
                .build());
        assertThat(newSingle.suspendedLosses().getFirst().realizations()).isEmpty();

        var partialMulti = calculate(household()
                .affiliations(List.of(alexControlsHoldco(2026)))
                .holdings(List.of(holding("holdco-n", "2026-01-31", 100)))
                .trades(List.of(
                        buy("2026-02-15", "holdco-n", 40),
                        buy("2026-02-20", "alex-n", 30),
                        sell("2026-03-01", "holdco-n", 100, "500", "1000"),
                        sell("2026-06-01", "alex-n", 10, "50", "50")))
                .thirtyDayPeriodsEndingBy(day("2026-12-31"))
                .build());
        assertThat(partialMulti.suspendedLosses().getFirst().realizations())
                .containsExactly(realization("2026-06-01", HOLDCO, "50"));
    }
}
