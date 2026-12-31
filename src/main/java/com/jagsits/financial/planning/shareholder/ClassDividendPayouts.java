package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.income.DividendIncome;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;

/**
 * A corporation's or a trust's payment is a dividend to it; a dependant's is paid into their account (or the
 * household's cash-flow account) and taxed on their return under TOSI.
 *
 * @param incomeClasses each of the incomes → the class it's paid on
 * @param toDependants  what's paid to dependants
 */
@Builder(toBuilder = true)
public record ClassDividendPayouts(
        List<Income> incomes,
        Map<IncomeId, ShareClassId> incomeClasses,
        List<CorporateFlow.Dividend> flows,
        List<ToDependant> toDependants,
        List<Warning> warnings) {

    public ClassDividendPayouts {
        incomes = List.copyOf(incomes);
        incomeClasses = Map.copyOf(incomeClasses);
        flows = List.copyOf(flows);
        toDependants = List.copyOf(toDependants);
        warnings = List.copyOf(warnings);
    }

    @Builder(toBuilder = true)
    public record ToDependant(
            PersonId personId, CorporationId corporationId, LocalDate date, DividendType type, Money amount) {

        public ToDependant {
            requireNonNull(personId);
            requireNonNull(corporationId);
            requireNonNull(date);
            requireNonNull(type);
            requireNonNull(amount);
        }
    }

    /**
     * The share of a payer's eligible or capital dividends declared on a day paid as non-eligible: what was past its
     * GRIP at the year end, or its CDA that day, as it elects (ITA s. 185.1(2), 184(3)).
     */
    @FunctionalInterface
    public interface NonEligibleShares {
        NonEligibleShares NONE = (_, _, _) -> Ratio.ZERO;

        Ratio of(CorporationId payer, LocalDate date, DividendType type);
    }

    public List<CorporateFlow.Dividend> flows(NonEligibleShares nonEligible) {
        var split = new ArrayList<CorporateFlow.Dividend>();
        for (var d : flows) {
            Money retyped = d.amount().times(nonEligible.of(d.corporationId(), d.date(), d.type()));
            if (retyped.isPositive()) {
                split.add(d.toBuilder()
                        .amount(retyped)
                        .type(DividendType.NON_ELIGIBLE)
                        .elected(d.type() == DividendType.ELIGIBLE)
                        .separate(d.type() == DividendType.CAPITAL)
                        .build());
            }
            split.add(d.toBuilder().amount(d.amount().minus(retyped)).build());
        }
        return split;
    }

    /** Inputs to {@link #of(Inputs)}. */
    @Builder(toBuilder = true)
    public record Inputs(
            List<Corporation> corporations,
            List<Taxpayer> taxpayers,
            List<IncomeId> planIncomeIds,
            AccountId cashFlowAccountId,
            Timeline timeline,
            LifeEvents events,
            Market market,
            Shareholders shareholders) {

        public Inputs {
            corporations = List.copyOf(corporations);
            taxpayers = List.copyOf(taxpayers);
            planIncomeIds = List.copyOf(planIncomeIds);
            requireNonNull(cashFlowAccountId);
            requireNonNull(timeline);
            requireNonNull(events);
            requireNonNull(market);
            requireNonNull(shareholders);
        }
    }

    /**
     * A person's share is a dividend income from the corporation (taxed, or split income in a TOSI year), after their
     * death their heir's (InheritedShares) from the next payment on. Each income's id names the corporation, the
     * dividend and the holder, with a suffix where that's an id the plan's incomes (or one made before it) already use.
     */
    public static ClassDividendPayouts of(Inputs inputs) {
        var corporations = inputs.corporations();
        var taxpayers = inputs.taxpayers();
        var planIncomeIds = inputs.planIncomeIds();
        var cashFlowAccountId = inputs.cashFlowAccountId();
        var timeline = inputs.timeline();
        var events = inputs.events();
        var market = inputs.market();
        var shareholders = inputs.shareholders();
        var taken = new HashSet<>(planIncomeIds);
        var incomes = new ArrayList<Income>();
        var classes = new HashMap<IncomeId, ShareClassId>();
        var payments = new ArrayList<CorporateFlow.Dividend>();
        var toDependants = new ArrayList<ToDependant>();
        var warnings = new ArrayList<Warning>();
        var corporationIds = corporations.stream().map(Corporation::getId).toList();
        var taxpayerIds = taxpayers.stream().map(Taxpayer::getId).collect(toSet());
        LocalDate planEnd = Years.lastDay(timeline.getLastYear());
        for (var c : corporations) {
            // One out of a pool is worked out by its corporation as its year starts (CorporateProjector).
            for (var d : c.getDividends()) {
                var fixed = d.getAmount().findFixed();
                if (fixed.isEmpty()) {
                    continue;
                }
                var perPayment = fixed.get();
                for (var period : periods(c, d, shareholders)) {
                    Map<PartyId, BigDecimal> shares = new LinkedHashMap<>();
                    shareholders
                            .on(c, period.from())
                            .forEach(h -> h.getHoldings().stream()
                                    .filter(holding -> holding.getShareClassId().equals(d.getShareClassId()))
                                    .forEach(holding ->
                                            shares.merge(h.getHolderId(), holding.getShares(), BigDecimal::add)));
                    BigDecimal total = shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                    LocalDate start = period.from();
                    LocalDate end = period.to();
                    for (var entry : shares.entrySet()) {
                        PartyId holder = entry.getKey();
                        Money amount = perPayment.getValue().times(Ratio.of(entry.getValue(), total));
                        var taxpayer = holder.findPerson().filter(taxpayerIds::contains);
                        if (taxpayer.isPresent()) {
                            var person = taxpayer.get();
                            var income = DividendIncome.builder()
                                    .id(unique(
                                            c.getId().value() + "." + d.getId().value() + "." + person.value(), taken))
                                    .name(d.displayName())
                                    .personId(person)
                                    .dividendType(d.getType())
                                    .payerId(c.getId())
                                    .amount(PlanAmount.Fixed.builder()
                                            .value(amount)
                                            .growth(perPayment.getGrowth())
                                            .build())
                                    .frequency(d.getFrequency())
                                    .starts(PlanDate.of(start))
                                    .ends(PlanDate.of(end))
                                    .toAccountId(cashFlowAccountId)
                                    .build();
                            incomes.add(income);
                            classes.put(income.getId(), d.getShareClassId());
                            LocalDate death = events.getDeath(person);
                            var inheritedFrom = d.getFrequency()
                                    .paymentDates(start)
                                    .takeWhile(x -> !x.isAfter(end))
                                    .filter(x -> x.isAfter(death))
                                    .findFirst();
                            InheritedShares.heir(events, person)
                                    .ifPresent(heir -> inheritedFrom.ifPresent(from -> {
                                        var inherited = income.toBuilder()
                                                .id(unique(
                                                        c.getId().value() + "."
                                                                + d.getId().value() + "." + heir.value() + ".from."
                                                                + person.value(),
                                                        taken))
                                                .personId(heir)
                                                .starts(PlanDate.of(from))
                                                .build();
                                        incomes.add(inherited);
                                        classes.put(inherited.getId(), d.getShareClassId());
                                    }));
                            continue;
                        }
                        boolean held = holder.findCorporation()
                                        .filter(corporationIds::contains)
                                        .isPresent()
                                || holder.findTrust().isPresent();
                        PartyId recipient = held ? holder : null;
                        var dates = d.getFrequency()
                                .paymentDates(d.getStartDate())
                                .dropWhile(x -> x.isBefore(start))
                                .takeWhile(x -> !x.isAfter(end) && !x.isAfter(planEnd))
                                .filter(x -> !x.isBefore(timeline.startDate()))
                                .toList();
                        for (var date : dates) {
                            Money payment = perPayment.getGrowth().grow(amount, Year.from(date), market);
                            payments.add(CorporateFlow.Dividend.builder()
                                    .date(date)
                                    .amount(payment)
                                    .corporationId(c.getId())
                                    .type(d.getType())
                                    .recipientId(recipient)
                                    .holderId(recipient == null ? holder : null)
                                    .shareClassId(d.getShareClassId())
                                    .origin(FlowOrigin.SCHEDULED)
                                    .build());
                            if (recipient == null) {
                                holder.findPerson()
                                        .ifPresent(person -> toDependants.add(ToDependant.builder()
                                                .personId(person)
                                                .corporationId(c.getId())
                                                .date(date)
                                                .type(d.getType())
                                                .amount(payment)
                                                .build()));
                            }
                        }
                    }
                }
            }
        }
        return ClassDividendPayouts.builder()
                .incomes(incomes)
                .incomeClasses(classes)
                .flows(payments)
                .toDependants(toDependants)
                .warnings(warnings)
                .build();
    }

    /**
     * The dividend's days, split where its class's holders change (Shareholders.changes): each part from its first
     * payment on or after the change, so a holder's income keeps the dividend's days.
     */
    private static List<Period> periods(Corporation c, Corporation.ClassDividend d, Shareholders shareholders) {
        var periods = new ArrayList<Period>();
        LocalDate from = d.getStartDate();
        for (var change : shareholders.changes(c)) {
            if (!change.isAfter(from)) {
                continue;
            }
            if (change.isAfter(d.getEndDate())) {
                break;
            }
            periods.add(Period.builder().from(from).to(change.minusDays(1)).build());
            var next = d.getFrequency()
                    .paymentDates(d.getStartDate())
                    .dropWhile(x -> x.isBefore(change))
                    .findFirst();
            if (next.isEmpty()) {
                return periods;
            }
            from = next.get();
        }
        if (!from.isAfter(d.getEndDate())) {
            periods.add(Period.builder().from(from).to(d.getEndDate()).build());
        }
        return periods;
    }

    @Builder
    private record Period(LocalDate from, LocalDate to) {
        Period {
            requireNonNull(from);
            requireNonNull(to);
        }
    }

    /** The id, or with the first suffix (#2, #3, ...) no income has taken. */
    private static IncomeId unique(String id, Set<IncomeId> taken) {
        var unique = IncomeId.of(id);
        for (int n = 2; !taken.add(unique); n++) {
            unique = IncomeId.of(id + "#" + n);
        }
        return unique;
    }
}
