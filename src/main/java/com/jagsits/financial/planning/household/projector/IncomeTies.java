package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A drawdown that levels a couple's incomes can leave their net incomes (line 23600) equal, where a rule that reads
 * which of the two exceeds the other's gives its amount to neither: one of them draws a dollar more, from their own
 * accounts in the drawdown's order, where that leaves the household less tax, the one that leaves it least (the owner,
 * 2026-11-14; docs/model/projection.md). Not in the plan's last year, whose balance is paid on December 31 after it by
 * draws that are income too.
 */
final class IncomeTies {

    private static final Money DOLLAR = Money.of(1);

    /** Whether a dollar was drawn. */
    boolean run(YearContext context, YearBooks books, YearEndTax tax, LocalDate date) {
        var order = context.policy().equalizedSources();
        Year year = context.year();
        if (order.isEmpty() || year.equals(context.timeline().getLastYear())) {
            return false;
        }
        boolean drawn = false;
        var income = books.income();
        var seen = new ArrayList<PersonId>();
        for (var person : context.timeline().people()) {
            var id = person.getId();
            seen.add(id);
            var spouse = context.events().findSpouse(id, year);
            if (spouse.isEmpty()
                    || seen.contains(spouse.get())
                    || context.events().diesIn(id, year)
                    || context.events().diesIn(spouse.get(), year)) {
                continue;
            }
            var asDrawn = income.of(TrialWithdrawals.NONE).byPerson();
            var netIncomes = tax.netIncomes(year, asDrawn);
            if (getRequired(netIncomes, id).compareTo(getRequired(netIncomes, spouse.get())) != 0) {
                continue;
            }
            Money lowest = tax.total(year, asDrawn);
            Map<HouseholdSource, Money> best = Map.of();
            PersonId drawer = id;
            for (var owner : List.of(id, spouse.get())) {
                var takes = dollar(owner, order, books, date);
                if (takes.isEmpty()) {
                    continue;
                }
                Money withIt = tax.total(
                        year, income.of(TrialWithdrawals.of(owner, takes, date)).byPerson());
                if (lowest.minus(withIt).isPositive()) {
                    lowest = withIt;
                    best = takes;
                    drawer = owner;
                }
            }
            if (!best.isEmpty()) {
                IncomeFills.draw(books, drawer, best, books.cashFlowAccount(), date);
                drawn = true;
            }
        }
        return drawn;
    }

    /** A dollar from the owner's own accounts among the drawdown's, in its order; none if they hold less. */
    private static Map<HouseholdSource, Money> dollar(
            PersonId owner, List<FundingSourceId> order, YearBooks books, LocalDate date) {
        Set<FundingSourceId> own = books.ledgers().stream()
                .filter(l -> l.isTaxableTo(owner))
                .map(l -> l.account().getId())
                .collect(toSet());
        var from = new ArrayList<Map.Entry<HouseholdSource, Money>>();
        for (var id : order) {
            if (!own.contains(id)) {
                continue;
            }
            var source = books.source(id);
            var offer = source.offer(date);
            Money most = source.fillMaximum(owner, offer.maximum(), date);
            if (offer.open() && most.isPositive() && source.canFill(owner, date)) {
                from.add(Map.entry(source, most));
            }
        }
        Money available = from.stream().map(Map.Entry::getValue).collect(Money.summing());
        return available.compareTo(DOLLAR) < 0 ? Map.of() : IncomeFills.allocate(from, DOLLAR);
    }
}
