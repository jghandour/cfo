package com.jagsits.financial.planning.household.projector;

import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.common.solver.Root;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.funding.IncomeFill;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;

/**
 * Taxable income rises about one for one with the withdrawal (less with pension splitting or attribution), so
 * {@link Root} finds it in a few steps.
 */
final class IncomeFills {

    static final int STEPS = 30;

    void run(
            YearContext context,
            YearBooks books,
            Function<TrialWithdrawals, Map<PersonId, Money>> taxableIncomes,
            LocalDate date) {
        Year year = context.year();
        for (var fill : context.policy().fills()) {
            for (var person : context.timeline().people()) {
                if (!context.events().isAlive(person.getId(), year)
                        || !fill.target().appliesTo(person, year, context.events())) {
                    continue;
                }
                // Each source that can top the person up, with the most it can give: a run of a corporation's pools,
                // its own room.
                var from = new ArrayList<Map.Entry<HouseholdSource, Money>>();
                for (var id : sources(fill, books, person)) {
                    var source = books.source(
                            switch (id) {
                                case DividendRun run -> run.corporationId();
                                case AccountId _, CorporationId _, DebtId _ -> id;
                            });
                    var offer = source.offer(date);
                    // A corporation fills only a person it can pay without TOSI this year.
                    Money most = switch (id) {
                        case DividendRun run ->
                            source.topUpRoom(
                                    person.getId(),
                                    run.run(),
                                    source.fillMaximum(person.getId(), offer.maximum(), date),
                                    date);
                        case AccountId _, CorporationId _, DebtId _ ->
                            source.fillMaximum(person.getId(), offer.maximum(), date);
                    };
                    if (offer.open() && most.isPositive() && source.canFill(person.getId(), date)) {
                        from.add(Map.entry(source, most));
                    }
                }
                Money available = from.stream().map(Map.Entry::getValue).collect(Money.summing());
                if (!available.isPositive()) {
                    continue;
                }
                Money target = fill.target().in(person, context.year());
                var solution = Root.rising(
                        w -> taxableIncomes
                                .apply(TrialWithdrawals.of(person.getId(), allocate(from, w), date))
                                .getOrDefault(person.getId(), Money.ZERO),
                        target,
                        Money.ZERO,
                        available,
                        STEPS);
                if (!solution.convergence().settled()) {
                    books.warnings().fillNotSettled(person.getId(), solution.convergence());
                }
                // Paid at the cent, the search's amount rounded half up (each source's most rounded down: allocate).
                Money amount = solution.value().min(available);
                if (!amount.isPositive()) {
                    continue;
                }
                var to = fill.findDepositTo().map(books::ledger).orElseGet(books::cashFlowAccount);
                draw(books, person.getId(), allocate(from, amount), to, date);
            }
        }
    }

    /**
     * Each take drawn for the person into {@code to}; what it doesn't accept (a TFSA past its room, a RRIF) goes to the
     * cash-flow account.
     */
    static void draw(
            YearBooks books, PersonId personId, Map<HouseholdSource, Money> takes, HouseholdLedger to, LocalDate date) {
        takes.forEach((source, take) -> {
            Money net = source.fill(personId, take, date);
            Money deposited = books.accept(to, net);
            books.deposit(to, deposited, date, HouseholdFlow.Reason.FILL, FlowOrigin.STRATEGY, Funders.by(personId));
            if (net.compareTo(deposited) > 0) {
                books.deposit(
                        books.cashFlowAccount(),
                        net.minus(deposited),
                        date,
                        HouseholdFlow.Reason.FILL,
                        FlowOrigin.STRATEGY,
                        Funders.by(personId));
            }
        });
    }

    private static List<FundingSourceId> sources(IncomeFill fill, YearBooks books, Taxpayer person) {
        Set<FundingSourceId> own = books.ledgers().stream()
                .filter(l -> l.isTaxableTo(person.getId()))
                .map(l -> l.account().getId())
                .collect(toSet());
        return fill.sources().stream()
                .filter(id -> own.contains(id) || id.findCorporation().isPresent())
                .toList();
    }

    /**
     * Splits an amount over sources in order, each up to what it can give at the cent; a source listed twice (a corporation's two
     * runs) takes both its parts.
     */
    static Map<HouseholdSource, Money> allocate(List<Map.Entry<HouseholdSource, Money>> sources, Money amount) {
        var takes = new LinkedHashMap<HouseholdSource, Money>();
        Money remaining = amount;
        for (var source : sources) {
            if (!remaining.isPositive()) {
                break;
            }
            Money take =
                    source.getValue().roundedTo(Money.CENT, RoundingMode.FLOOR).min(remaining);
            takes.merge(source.getKey(), take, Money::plus);
            remaining = remaining.minus(take);
        }
        return takes;
    }
}
