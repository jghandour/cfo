package com.jagsits.financial.planning.investment;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class CapitalPropertyRequestsOfTradesTest implements WithAssertions {

    private static final AccountId ACCOUNT = AccountId.of("holdco-investments");
    private static final PartyId HOLDCO = CorporationId.of("holdco");

    /** The plan's type of each investment goes to the calculator's properties; one not typed is left out (a share). */
    @Test
    void eachInvestmentsTypeGoesToTheRequest() {
        var trades = new PropertyTrades(Map.of(ACCOUNT, Set.of(HOLDCO)), Set.of());
        var portfolio = new Portfolio(List.of(
                investment("etf", "XEQT", Investment.Type.UNIT_OF_A_MUTUAL_FUND_TRUST),
                investment("bond", "GOC-2030", Investment.Type.DEBT_OF_A_GOVERNMENT),
                investment("stock", "ABC", null)));
        trades.opened(ACCOUNT, portfolio, LocalDate.parse("2027-01-01"));

        var request = new CapitalPropertyRequests(trades, (party, _) -> Set.of(party), Map.of()).request();

        assertThat(request.getProperties())
                .containsExactlyInAnyOrder(
                        CapitalPropertyRequest.Property.builder()
                                .security("XEQT")
                                .type(CapitalPropertyRequest.Property.Type.MUTUAL_FUND_UNIT)
                                .build(),
                        CapitalPropertyRequest.Property.builder()
                                .security("GOC-2030")
                                .type(CapitalPropertyRequest.Property.Type.BOND)
                                .build());
    }

    /**
     * An account deemed disposed of at its owner's death names who takes it (s. 70(5)(b)) and books no reacquisition
     * (the taker acquires its units at the death, the same property); a request over the death keeps the deceased its
     * owner, the next year's trades the taker's in the calculator.
     */
    @Test
    void anAccountPassingAtDeathNamesItsTakerAndKeepsItsOwner() {
        var alex = PersonId.of("alex");
        var kit = PersonId.of("kit");
        var account = AccountId.of("alex-non-registered");
        var death = LocalDate.parse("2030-12-31");
        var portfolio = new Portfolio(List.of(investment("etf", "XEQT", null)));
        var deathYear = new PropertyTrades(Map.of(account, Set.of(alex)), Set.of());
        var before = PropertyTrades.positions(account, portfolio);
        deathYear.disposedAtDeath(account, portfolio, before, death, Map.of());
        deathYear.passesAtDeath(account, portfolio, alex, kit, death);
        var nextYear = new PropertyTrades(Map.of(account, Set.of(kit)), Set.of());
        nextYear.opened(account, portfolio, LocalDate.parse("2031-01-01"));
        var affiliation = new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
                return CapitalPropertyRequest.YearAffiliations.builder()
                        .year(year)
                        .build();
            }

            @Override
            public Optional<LocalDate> findDateOfDeath(PersonId person) {
                return person.equals(alex) ? Optional.of(death) : Optional.empty();
            }
        };

        for (var merged : List.of(merge(deathYear, nextYear), merge(nextYear, deathYear))) {
            var request = new CapitalPropertyRequests(merged, affiliation, Map.of()).request();

            assertThat(request.getAccounts())
                    .containsExactly(CapitalPropertyRequest.Account.builder()
                            .id(account)
                            .ownerId(alex)
                            .acquiredAtDeathById(kit)
                            .build());
            assertThat(request.getTrades())
                    .containsExactly(CapitalPropertyRequest.Disposition.builder()
                            .date(death)
                            .accountId(account)
                            .security("XEQT")
                            .units(Money.of(1_000).amount())
                            .proceeds(Money.of(1_000))
                            .adjustedCostBase(Money.of(1_000))
                            .atDeath(true)
                            .build());
            assertThat(request.getPeople())
                    .extracting(CapitalPropertyRequest.Person::getId)
                    .contains(alex, kit);
        }
    }

    /**
     * Alex dies at the end of 2030 and his account passes to Sam; she dies at the end of 2031 and it passes to her estate.
     * A request over the three years, merged in any order, keeps Alex its owner and names both deaths' takers in turn,
     * so the units Sam acquired at his death stay hers through 2031 (s. 54 (a), (b) for her own losses then) and her
     * estate's from her death: neither death's disposition moves a unit.
     */
    @Test
    void anAccountPassingAtTwoDeathsNamesEachTakerInTurn() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var estate = TrustId.estateOf(sam);
        var account = AccountId.of("alex-non-registered");
        var alexDies = LocalDate.parse("2030-12-31");
        var samDies = LocalDate.parse("2031-12-31");
        var portfolio = new Portfolio(List.of(investment("etf", "XEQT", null)));
        var before = PropertyTrades.positions(account, portfolio);
        var first = new PropertyTrades(Map.of(account, Set.of(alex)), Set.of());
        first.disposedAtDeath(account, portfolio, before, alexDies, Map.of());
        first.passesAtDeath(account, portfolio, alex, sam, alexDies);
        var second = new PropertyTrades(Map.of(account, Set.of(sam)), Set.of());
        second.opened(account, portfolio, LocalDate.parse("2031-01-01"));
        second.disposedAtDeath(account, portfolio, before, samDies, Map.of());
        second.passesAtDeath(account, portfolio, sam, estate, samDies);
        var third = new PropertyTrades(Map.of(account, Set.of(estate)), Set.of());
        third.opened(account, portfolio, LocalDate.parse("2032-01-01"));
        var deaths = Map.of(alex, alexDies, sam, samDies);
        var affiliation = new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
                return CapitalPropertyRequest.YearAffiliations.builder()
                        .year(year)
                        .build();
            }

            @Override
            public Optional<LocalDate> findDateOfDeath(PersonId person) {
                return Optional.ofNullable(deaths.get(person));
            }
        };
        var years = List.of(first, second, third);
        var orders = List.of(
                List.of(0, 1, 2),
                List.of(0, 2, 1),
                List.of(1, 0, 2),
                List.of(1, 2, 0),
                List.of(2, 0, 1),
                List.of(2, 1, 0));

        for (var order : orders) {
            var merged = merge(merge(years.get(order.get(0)), years.get(order.get(1))), years.get(order.get(2)));
            var request = new CapitalPropertyRequests(merged, affiliation, Map.of()).request();

            assertThat(request.getAccounts())
                    .as("merged in the order %s", order)
                    .containsExactly(CapitalPropertyRequest.Account.builder()
                            .id(account)
                            .ownerId(alex)
                            .acquiredAtDeathById(sam)
                            .acquiredAtLaterDeaths(List.of(CapitalPropertyRequest.LaterDeath.builder()
                                    .deceasedId(sam)
                                    .acquiredById(estate)
                                    .build()))
                            .build());
            assertThat(request.getTrades())
                    .extracting(CapitalPropertyRequest.Trade::getDate)
                    .containsExactly(alexDies, samDies);
            assertThat(request.getPeople())
                    .extracting(
                            CapitalPropertyRequest.Person::getId,
                            p -> p.findDateOfDeath().orElse(null))
                    .contains(tuple(alex, alexDies), tuple(sam, samDies));
            assertThat(request.getTrusts())
                    .extracting(CapitalPropertyRequest.Trust::getId)
                    .contains(estate);
        }
    }

    @Test
    void anAccountPassingAtThreeDeathsNamesEachTakerInTurn() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var kit = PersonId.of("kit");
        var familyTrust = TrustId.of("family-trust");
        var account = AccountId.of("alex-non-registered");
        var alexDies = LocalDate.parse("2030-12-31");
        var samDies = LocalDate.parse("2031-12-31");
        var kitDies = LocalDate.parse("2032-12-31");
        var portfolio = new Portfolio(List.of(investment("etf", "XEQT", null)));
        var before = PropertyTrades.positions(account, portfolio);
        var first = new PropertyTrades(Map.of(account, Set.of(alex)), Set.of());
        first.disposedAtDeath(account, portfolio, before, alexDies, Map.of());
        first.passesAtDeath(account, portfolio, alex, sam, alexDies);
        var second = new PropertyTrades(Map.of(account, Set.of(sam)), Set.of());
        second.opened(account, portfolio, LocalDate.parse("2031-01-01"));
        second.disposedAtDeath(account, portfolio, before, samDies, Map.of());
        second.passesAtDeath(account, portfolio, sam, kit, samDies);
        var third = new PropertyTrades(Map.of(account, Set.of(kit)), Set.of());
        third.opened(account, portfolio, LocalDate.parse("2032-01-01"));
        third.disposedAtDeath(account, portfolio, before, kitDies, Map.of());
        third.passesAtDeath(account, portfolio, kit, familyTrust, kitDies);
        var fourth = new PropertyTrades(Map.of(account, Set.of(familyTrust)), Set.of());
        fourth.opened(account, portfolio, LocalDate.parse("2033-01-01"));
        var deaths = Map.of(alex, alexDies, sam, samDies, kit, kitDies);
        var affiliation = new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
                return CapitalPropertyRequest.YearAffiliations.builder()
                        .year(year)
                        .build();
            }

            @Override
            public Optional<LocalDate> findDateOfDeath(PersonId person) {
                return Optional.ofNullable(deaths.get(person));
            }
        };
        var years = List.of(first, second, third, fourth);

        for (var order : orders(List.of(0, 1, 2, 3))) {
            var merged = years.get(order.getFirst());
            for (int i : order.subList(1, order.size())) {
                merged = merge(merged, years.get(i));
            }
            var request = new CapitalPropertyRequests(merged, affiliation, Map.of()).request();

            assertThat(request.getAccounts())
                    .as("merged in the order %s", order)
                    .containsExactly(CapitalPropertyRequest.Account.builder()
                            .id(account)
                            .ownerId(alex)
                            .acquiredAtDeathById(sam)
                            .acquiredAtLaterDeaths(List.of(
                                    CapitalPropertyRequest.LaterDeath.builder()
                                            .deceasedId(sam)
                                            .acquiredById(kit)
                                            .build(),
                                    CapitalPropertyRequest.LaterDeath.builder()
                                            .deceasedId(kit)
                                            .acquiredById(familyTrust)
                                            .build()))
                            .build());
            assertThat(request.getTrades())
                    .as("merged in the order %s", order)
                    .extracting(CapitalPropertyRequest.Trade::getDate)
                    .containsExactly(alexDies, samDies, kitDies);
            assertThat(request.getTrusts())
                    .extracting(CapitalPropertyRequest.Trust::getId)
                    .contains(familyTrust);
        }
    }

    /**
     * A family trust's shares worth $1,500 at a cost of $1,000 at the end of its s. 104(4) day: the trust's capital gain
     * on them that day is $500, and the shares reacquired the next day carry it, so a later loss on them takes s.
     * 112(3.3), its (a)(iii)(B) the $500, not (3.2).
     */
    @Test
    void theSharesReacquiredAtATrustsDeemedDispositionDayCarryItsGain() {
        var trust = TrustId.of("family-trust");
        var account = AccountId.of("family-trust-investments");
        var day = LocalDate.parse("2030-06-30");
        var investment = investment("stock", "ABC", null);
        var portfolio = new Portfolio(List.of(investment));
        var held = PropertyTrades.Held.of(account, investment);
        var trades = new PropertyTrades(Map.of(account, Set.of(trust)), Set.of());
        trades.reacquired(
                account,
                portfolio,
                Map.of(
                        held,
                        PropertyTrades.Position.builder()
                                .value(Money.of(1_500))
                                .costBase(Money.of(1_000))
                                .build()),
                day);

        var lot = trades.dividendsTaken(held).held().get(day.plusDays(1));

        assertThat(lot).isNotNull();
        assertThat(Optional.ofNullable(lot.deemedGain()).map(g -> g.toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                .contains(Money.of(500));
    }

    /** Every order of a list's items. */
    private static List<List<Integer>> orders(List<Integer> items) {
        if (items.size() <= 1) {
            return List.of(items);
        }
        var orders = new ArrayList<List<Integer>>();
        for (int i = 0; i < items.size(); i++) {
            var rest = new ArrayList<>(items);
            Integer first = rest.get(i);
            rest.subList(i, i + 1).clear();
            for (var order : orders(rest)) {
                var each = new ArrayList<Integer>();
                each.add(first);
                each.addAll(order);
                orders.add(each);
            }
        }
        return orders;
    }

    private static PropertyTrades merge(PropertyTrades first, PropertyTrades then) {
        var merged = first.copy();
        merged.merge(then);
        return merged;
    }

    private static Investment investment(String id, String security, Investment.@Nullable Type type) {
        return Investment.builder()
                .id(InvestmentId.of(id))
                .security(security)
                .type(type)
                .balance(Money.of(1_000))
                .adjustedCostBase(Money.of(1_000))
                .annualReturnRate(Rate.ZERO)
                .build();
    }
}
