package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.shareholder.FrozenShares;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import lombok.With;

/**
 * One round's run of the plan: the household's years and the corporations', and what the run leaves for its estates and
 * the trusts' next round.
 *
 * @param afterPlan what reworks once the household's last year was settled leave the estate to owe
 * @param reworkedForEstatesLeft by the deceased whose estate left the household, what reworking their returns after
 *     their final return's balance was settled leaves that estate to pay (negative: owed to it)
 * @param windUpLosses a hypothetical wind-up's losses carried back to the corporations' years run
 * @param toTrusts what the household's superficial losses added to the cost base of what the trusts bought, by the
 *     day (s. 53(1)(f)), for their next round
 * @param trades every owner's trades through the run, which the trusts' losses are tested against as their years are
 *     worked (s. 40(3.3), (3.4))
 * @param receivedOnSharesThroughDeaths by corporation, what each person who dies in the plan received on its shares
 *     through their death, as s. 112(3)(a) counts it against their loss at the death (s. 70(5))
 */
@With
@Builder(toBuilder = true)
public record PlanRun(
        List<AccountsYear> accounts,
        List<CorporationsYear> corporations,
        AccountSimulation.AfterPlan afterPlan,
        Map<PersonId, Money> reworkedForEstatesLeft,
        WindUpLosses windUpLosses,
        Map<LocalDate, Map<PropertyTrades.Held, Money>> toTrusts,
        TradeRecord trades,
        Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> freezeRedemptions,
        Map<CorporationId, List<DividendReceived>> receivedOnSharesThroughDeaths) {

    public static PlanRunBuilder builder() {
        return new PlanRunBuilder().freezeRedemptions(Map.of()).receivedOnSharesThroughDeaths(Map.of());
    }

    public PlanRun {
        accounts = List.copyOf(accounts);
        corporations = List.copyOf(corporations);
        requireNonNull(afterPlan);
        reworkedForEstatesLeft = Map.copyOf(reworkedForEstatesLeft);
        requireNonNull(windUpLosses);
        toTrusts = Map.copyOf(toTrusts);
        requireNonNull(trades);
        freezeRedemptions = freezeRedemptions == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(freezeRedemptions));
        receivedOnSharesThroughDeaths = receivedOnSharesThroughDeaths == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(receivedOnSharesThroughDeaths));
    }

    static PlanRun of(
            List<AccountsYear> accounts,
            List<CorporationsYear> corporations,
            WindUpLosses windUpLosses,
            TradeRecord trades) {
        return of(accounts, corporations, windUpLosses, trades, Map.of());
    }

    static PlanRun of(
            List<AccountsYear> accounts,
            List<CorporationsYear> corporations,
            WindUpLosses windUpLosses,
            TradeRecord trades,
            Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> freezeRedemptions) {
        return PlanRun.builder()
                .accounts(accounts)
                .corporations(corporations)
                .afterPlan(AccountSimulation.AfterPlan.NONE)
                .reworkedForEstatesLeft(Map.of())
                .windUpLosses(windUpLosses)
                .toTrusts(Map.of())
                .trades(trades)
                .freezeRedemptions(freezeRedemptions)
                .build();
    }

    AccountsYear accountsIn(Year year) {
        return accounts.stream()
                .filter(a -> a.year().equals(year))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No accounts year " + year));
    }

    public CorporationsYear corporationsIn(Year year) {
        return corporations.stream()
                .filter(c -> c.year().equals(year))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No corporations year " + year));
    }

    List<TablesUsed> tablesUsed() {
        var read = new ArrayList<TablesUsed>();
        accounts.forEach(year -> read.addAll(year.tables()));
        corporations.forEach(year -> year.allRows().forEach(c -> read.addAll(c.tables())));
        return read;
    }

    Function<Year, Map<PersonId, Map<CorporationId, Money>>> paidByCorporations(ProjectionRequest plan) {
        var corporations =
                plan.getCorporations().stream().map(Corporation::getId).collect(toSet());
        var incomes = plan.getIncomes();
        var byYear = accounts.stream().collect(toMap(AccountsYear::year, identity()));
        return year -> {
            var accounts = byYear.get(year);
            if (accounts == null) {
                return Map.of();
            }
            var paid = new LinkedHashMap<PersonId, Map<CorporationId, Money>>();
            // Wind-up dividends (MANDATORY) are closing distributions, not wasting-freeze redemptions.
            var beforeClosing = accounts.incomes().stream()
                    .filter(i -> i.origin() != FlowOrigin.MANDATORY)
                    .toList();
            YearResults.dividends(beforeClosing, incomes, accounts.corporateDividends())
                    .forEach((person, dividends) -> dividends.byPayer().forEach((payer, amount) -> {
                        switch (payer) {
                            case PersonDividends.Payer.Corporation c
                            when corporations.contains(c.id()) ->
                                paid.computeIfAbsent(person, _ -> new LinkedHashMap<>())
                                        .merge(c.id(), amount.total(), Money::plus);
                            case PersonDividends.Payer.Corporation _, PersonDividends.Payer.Other _ -> {}
                        }
                    }));
            accounts.capitalReturnedByCorporation().forEach((corpId, byPerson) -> {
                if (corporations.contains(corpId)) {
                    byPerson.forEach((person, amount) -> paid.computeIfAbsent(person, _ -> new LinkedHashMap<>())
                            .merge(corpId, amount, Money::plus));
                }
            });
            return paid;
        };
    }
}
